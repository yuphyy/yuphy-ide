package yuphy.engine.llm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.SSLException;

/** Turns refusals of providers and broken connections into messages the user understands. */
final class ProviderErrors {
    /** How providers say that the conversation does not fit. */
    private static final List<String> TOO_LONG =
            List.of(
                    "context_length",
                    "context length",
                    "context window",
                    "maximum context",
                    "too many tokens",
                    "prompt is too long",
                    "number of input tokens",
                    "input is too long",
                    "maximum prompt length",
                    "reduce the length");

    private ProviderErrors() {}

    static LlmException inAnswer(JsonObject o, Endpoint ep) {
        JsonElement e = o.get("error");
        int code = 0;
        if (e.isJsonObject()) {
            JsonObject eo = e.getAsJsonObject();
            for (String f : List.of("code", "status", "httpCode")) {
                int c = Json.number(eo, f);
                if (c >= 400 && c < 600) code = c;
            }
        }
        return refusal(code == 0 ? 500 : code, Json.GSON.toJson(o), ep, -1);
    }

    /** The provider's own words from an error body of any of the usual shapes. */
    static String errorText(String body) {
        JsonObject o = Json.parse(body);
        if (o == null) {
            String t =
                    body.replaceAll("(?s)<(script|style)[^>]*>.*?</\\1>", " ")
                            .replaceAll("<[^>]+>", " ")
                            .replaceAll("\\s+", " ")
                            .trim();
            return clip(t);
        }
        JsonElement e = o.get("error");
        if (e != null && e.isJsonObject()) {
            JsonObject eo = e.getAsJsonObject();
            String m = Json.text(eo, "message");
            if (m == null) m = Json.text(eo, "grpcMessage");
            JsonElement meta = eo.get("metadata"); // OpenRouter puts the real reason here
            if (meta != null
                    && meta.isJsonObject()
                    && Json.text(meta.getAsJsonObject(), "raw") != null) {
                m = (m == null ? "" : m + ": ") + Json.text(meta.getAsJsonObject(), "raw");
            }
            if (m != null) return clip(m);
        } else if (e != null && e.isJsonPrimitive()) {
            String m = Json.text(o, "message");
            return clip(m != null && !m.isBlank() ? m : e.getAsString());
        }
        for (String f : List.of("message", "detail", "error_description")) {
            JsonElement m = o.get(f);
            if (m != null && m.isJsonPrimitive()) return clip(m.getAsString());
            if (m != null && !m.isJsonNull()) return clip(Json.GSON.toJson(m));
        }
        return clip(body);
    }

    /** What a refusal means, in words for the user. */
    private record Reason(LlmException.Kind kind, String text) {}

    static LlmException refusal(int status, String body, Endpoint ep, long retryAfter) {
        String said = hide(errorText(body), ep.key());
        String all = (said + " " + body).toLowerCase(Locale.ROOT);
        Reason reason = reason(status, all, ep);
        LlmException e =
                new LlmException(
                        reason.kind,
                        status,
                        reason.text + (said.isBlank() ? "" : "\n" + said),
                        retryAfter);
        e.noTools = reason.kind == LlmException.Kind.BAD_REQUEST && mentionsTools(all);
        return e;
    }

    /**
     * @param said the whole answer in small letters
     */
    private static Reason reason(int status, String said, Endpoint ep) {
        if (status == 401 || status == 403)
            return new Reason(LlmException.Kind.AUTH, keyRefused(status, ep));
        if (isTooLong(status, said))
            return new Reason(
                    LlmException.Kind.CONTEXT,
                    Lang.t(
                            "The conversation does not fit the model's context.",
                            "Разговор не помещается в контекст модели."));
        return switch (status) {
            case 402 ->
                    new Reason(
                            LlmException.Kind.AUTH,
                            Lang.t(
                                    "The provider asks for payment (402): top up the balance.",
                                    "Провайдер требует оплату (402): пополните баланс."));
            case 404 -> new Reason(LlmException.Kind.NOT_FOUND, notFound(ep));
            case 407 ->
                    new Reason(
                            LlmException.Kind.CONFIG,
                            Lang.t(
                                    "The proxy asks for a login (407). Check the proxy settings.",
                                    "Прокси требует вход (407). Проверьте настройки прокси."));
            case 429 -> tooMany(said);
            default -> otherReason(status, said);
        };
    }

    private static Reason otherReason(int status, String said) {
        if (status >= 500 || status == 408)
            return new Reason(
                    LlmException.Kind.SERVER,
                    Lang.t("An error on the provider's side (", "Ошибка на стороне провайдера (")
                            + status
                            + ").");
        if (status >= 300 && status < 400)
            return new Reason(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                                    "The API address redirects to another page (",
                                    "Адрес API перенаправляет на другую страницу (")
                            + status
                            + Lang.t(
                                    "). Check it in the settings: it usually ends with /v1.",
                                    "). Проверьте его в настройках: обычно он заканчивается на"
                                            + " /v1."));
        return new Reason(
                LlmException.Kind.BAD_REQUEST,
                Lang.t("The provider rejected the request (", "Провайдер отклонил запрос (")
                        + status
                        + ")."
                        + (mentionsTools(said)
                                ? Lang.t(
                                        " It seems that the model or the provider does not support"
                                                + " tool calling, and the agent cannot work without"
                                                + " it. Choose another model.",
                                        " Похоже, модель или провайдер не поддерживает вызов"
                                                + " функций (tools): без него агент не работает."
                                                + " Выберите другую модель.")
                                : ""));
    }

    private static String keyRefused(int status, Endpoint ep) {
        String hint;
        if (ep.key() == null || ep.key().isBlank())
            hint =
                    Lang.t(
                            "The API key is not set. Enter it in the settings.",
                            "API key не указан. Введите его в настройках.");
        else if (Provider.isYandex(ep.baseUrl()))
            hint =
                    Lang.t(
                            "Check the API key: it must belong to a service account from the folder"
                                    + " named in the model URI, with the role"
                                    + " ai.languageModels.user.",
                            "Проверьте API key и что он создан для сервисного аккаунта из каталога,"
                                    + " указанного в Model URI, с ролью ai.languageModels.user.");
        else
            hint =
                    Lang.t(
                            "Check the API key in the settings and whether it may use this model.",
                            "Проверьте API key в настройках и доступ ключа к этой модели.");
        return Lang.t("The provider did not accept the key (", "Провайдер не принял ключ (")
                + status
                + "). "
                + hint;
    }

    private static boolean isTooLong(int status, String said) {
        if (status == 413) return true;
        return (status == 400 || status == 422 || status == 500)
                && TOO_LONG.stream().anyMatch(said::contains);
    }

    private static String notFound(Endpoint ep) {
        return Lang.t(
                        "The provider did not find the address or the model (404). Check the API"
                                + " address (",
                        "Провайдер не нашёл адрес или модель (404). Проверьте адрес API (")
                + ep.baseUrl()
                + Lang.t(") and the model (", ") и Model URI (")
                + ep.model()
                + ").";
    }

    private static Reason tooMany(String said) {
        if (said.contains("insufficient_quota") || said.contains("billing"))
            return new Reason(
                    LlmException.Kind.AUTH,
                    Lang.t(
                            "The provider says the quota or the balance is used up (429).",
                            "У провайдера закончилась квота или деньги на счёте (429)."));
        return new Reason(
                LlmException.Kind.RATE,
                Lang.t(
                        "Too many requests to the provider (429).",
                        "Слишком много запросов к провайдеру (429)."));
    }

    static LlmException network(Exception e, Endpoint ep) {
        String host = Provider.host(ep.baseUrl());
        String why;
        LlmException.Kind kind = LlmException.Kind.NETWORK;
        Throwable t = e;
        while (t.getCause() != null
                && !(t instanceof SSLException)
                && !(t instanceof UnknownHostException)) t = t.getCause();
        if (t instanceof SSLException || e instanceof SSLException) {
            kind = LlmException.Kind.CONFIG;
            why =
                    Lang.t(
                                    "could not set up a secure connection (",
                                    "не удалось установить защищённое соединение (")
                            + t.getMessage()
                            + Lang.t(
                                    "). If the provider has a corporate certificate, ",
                                    "). Если у провайдера корпоративный сертификат, ")
                            + Lang.t(
                                    "add it to the trusted certificates of the system",
                                    "добавьте его в доверенные сертификаты системы");
        } else if (e instanceof HttpConnectTimeoutException) {
            why =
                    Lang.t(
                            "the server did not answer the connection",
                            "сервер не ответил на подключение");
        } else if (e instanceof HttpTimeoutException) {
            why = Lang.t("the server did not answer in time", "сервер не ответил вовремя");
        } else if (t instanceof UnknownHostException || t instanceof UnresolvedAddressException) {
            why = Lang.t("the address was not found", "адрес не найден");
        } else if (e instanceof ConnectException) {
            why = Lang.t("the connection failed", "подключение не удалось");
        } else {
            why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return new LlmException(
                kind,
                Lang.t("No connection to the provider ", "Нет связи с провайдером ")
                        + host
                        + ": "
                        + hide(why, ep.key())
                        + ".");
    }

    /** Some providers repeat the key in their messages; it must not get into the chat history. */
    private static String hide(String s, String key) {
        return key == null || key.length() < 6 ? s : s.replace(key, "***");
    }

    static String clip(String s) {
        String t = s.trim();
        return t.length() > 1200 ? t.substring(0, 1200) + "…" : t;
    }

    static boolean mentionsTools(String body) {
        return body.contains("tool") || body.contains("function");
    }
}
