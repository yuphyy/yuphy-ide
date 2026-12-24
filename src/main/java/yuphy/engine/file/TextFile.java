// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * A text file as the agent works with it: "\n" line ends and no BOM. Encoding, line ends and BOM
 * are remembered, so that an edit changes only what it is meant to change.
 */
public record TextFile(String text, Charset charset, boolean bom, boolean crlf) {
    private static final Charset CYRILLIC = Charset.forName("windows-1251");
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /** Null when the file is not text. */
    public static TextFile read(Path f) throws IOException {
        return decode(Files.readAllBytes(f));
    }

    public static TextFile decode(byte[] b) {
        boolean bom = b.length >= 3 && b[0] == BOM[0] && b[1] == BOM[1] && b[2] == BOM[2];
        byte[] body = bom ? Arrays.copyOfRange(b, 3, b.length) : b;
        if (binary(body)) return null;
        String s = strict(body, StandardCharsets.UTF_8);
        Charset cs = StandardCharsets.UTF_8;
        if (s == null) {
            cs = CYRILLIC;
            s = strict(body, cs);
            if (s == null || !Arrays.equals(s.getBytes(cs), body)) return null;
        }
        int crlf = count(s, "\r\n"), lf = count(s, "\n") - crlf;
        boolean windows = crlf > lf;
        return new TextFile(s.replace("\r\n", "\n"), cs, bom, windows);
    }

    public static boolean binary(byte[] b) {
        int n = Math.min(b.length, 8192);
        for (int i = 0; i < n; i++) if (b[i] == 0) return true;
        return false;
    }

    public static String strict(byte[] b, Charset cs) {
        try {
            return cs.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + what.length())) n++;
        return n;
    }

    /**
     * Writes new text the way the file was written; characters missing in an old encoding turn it
     * into UTF-8.
     */
    public void write(Path f, String newText) throws IOException {
        Files.write(f, encode(newText));
    }

    /** The bytes can also be staged for a checked replacement by the editor. */
    public byte[] encode(String newText) {
        String t = newText.replace("\r\n", "\n");
        if (crlf) t = t.replace("\n", "\r\n");
        Charset cs = charset.newEncoder().canEncode(t) ? charset : StandardCharsets.UTF_8;
        byte[] body = t.getBytes(cs);
        if (bom) {
            byte[] all = new byte[body.length + 3];
            System.arraycopy(BOM, 0, all, 0, 3);
            System.arraycopy(body, 0, all, 3, body.length);
            body = all;
        }
        return body;
    }

    /** False for a binary file and for one that cannot be read. */
    public static boolean isText(Path f) {
        try (InputStream in = Files.newInputStream(f)) {
            return !binary(in.readNBytes(8192));
        } catch (IOException e) {
            return false;
        }
    }
}
