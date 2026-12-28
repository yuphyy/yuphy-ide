# Contributing to yuphy IDE

[По-русски](#как-помочь-проекту)

You can [describe a bug](../.github/ISSUE_TEMPLATE/bug_report.md) or [suggest a feature](../.github/ISSUE_TEMPLATE/feature_request.md) in English or Russian. You can fill in the template locally without building the IDE. Remove personal data and secrets from text, logs and screenshots.

For security concerns, follow [the private reporting steps](../SECURITY.md).

## Run the IDE locally

You'll need Git, JDK 21 and Node.js 18 or later with npm. The repository includes the Gradle wrapper. On Windows install Git for Windows with Git Bash. The first build downloads dependencies.

From the repository root, install the formatters once and launch the IDE.

**Windows PowerShell**

```powershell
npm.cmd install
.\gradlew.bat run
```

**macOS, Linux or Git Bash**

```sh
npm install
./gradlew run
```

Close the window to finish the command. In the examples below, keep using `npm.cmd` and `.\gradlew.bat` in PowerShell. For download errors, see [If something goes wrong](../README.md#if-something-goes-wrong).

## Make a change

Keep the [author attribution](../NOTICE.md) when redistributing the project’s original code, assets or documentation. If you split a file, keep its notice in the files that contain the original material. You can credit your own contributions separately.

Read [the project context](CONTEXT.md) and [the repository rules](../AGENTS.md) first. Both are in Russian. [Architecture](ARCHITECTURE.md) maps features to packages and explains where to add code. Use one branch per task. Keep refactoring and new behavior in separate commits.

- **Strings.** Put both languages together in `tr("Save", "Сохранить")` in Kotlin or `Lang.t("Save", "Сохранить")` in Java. For counts use `count(n, "file", "files", "файл", "файла", "файлов")`.
- **Tests.** Cover new behavior. For a fix, reproduce the bug with a failing test first. Keep existing checks intact.
- **Documentation.** Update both languages in the [README](../README.md) after every task, including changes to documentation and CI. Keep both [English](ARCHITECTURE.md) and [Russian](ARCHITECTURE.ru.md) architecture guides current. Use the [context index](CONTEXT.md) to find the relevant topic and record important decisions and their reasons there.

Discuss new dependencies, external addresses, agent permissions, changes to user guarantees or removal of existing features with the owner first.

## Register a test

Use the same package as the code under test, in `src/test/java` or `src/test/kotlin`. Add a named case with `test(…)`. For a new suite, import it in the matching runner and call it from `main` before cleanup and `TestRun.finish()`. The standard Gradle `test` task is disabled.

| Area | Example to follow | Runner and call | Run just this suite |
| --- | --- | --- | --- |
| Java engine | [EffortsTest.java](../src/test/java/yuphy/engine/llm/EffortsTest.java) | [EngineTests.java](../src/test/java/yuphy/engine/EngineTests.java) calls `EffortsTest.run()` | `./gradlew engineTest` |
| Kotlin desktop | [TaskTokensTests.kt](../src/test/kotlin/yuphy/desktop/domain/team/TaskTokensTests.kt) | [DesktopTests.kt](../src/test/kotlin/yuphy/desktop/DesktopTests.kt) calls `taskTokensTests()` | `./gradlew desktopTest` |

Use [FakeProvider](../src/test/java/yuphy/engine/testing/FakeProvider.java) or [FakeMcp](../src/test/java/yuphy/engine/testing/FakeMcp.java) for service calls. Tests need no real server or key. For a desktop test that needs a project, pass the shared [Bench](../src/test/kotlin/yuphy/desktop/testing/Bench.kt) before `bench.close()`. Check that the new test name appears in the output.

## Before review

```sh
npm run format
npm run format:check
./gradlew selfTest
```

`format` rewrites Java and Kotlin sources. `format:check` only checks them. `selfTest` runs both suites, including the repository rules. The [build workflow](../.github/workflows/build.yml) also checks that the packaged window opens on Windows, macOS and Linux.

To reproduce the CI test steps locally on any of the three platforms, run `./gradlew testClasses` followed by `./gradlew selfTest -PparallelDesktop=true`. Allow at least two Gradle workers for concurrent execution. The test log shows suite durations and marks individual checks taking five seconds or longer with `slow`. Compare both CI steps on the same runner type. Queue time is separate.

Each pull request runs the full matrix. A new commit cancels older runs for that PR. After a merge into `main` or `master`, the **plan** job links to the successful PR run if both parents, the tree and all required steps match. Otherwise the full matrix runs again. Direct commits, squash merges and manual runs get full checks. Use **Actions → build → Run workflow** to rebuild without publishing.

Only a push of a `v*` tag can publish. With the same proof, it skips repeated `format:check` and `selfTest` runs. It always builds fresh packages, opens each app and verifies the archives and checksums from that run.

For UI changes, run `./gradlew run` and inspect the changed screen in both languages and both themes. In the [pull request template](../.github/PULL_REQUEST_TEMPLATE.md), include what you tested, failures and anything you skipped. On Windows, the `paths outside the project` test needs permission to create symbolic links. If Windows denies it, include that in your report.

The owner handles opening GitHub issues, publishing changes and releasing versions separately.

---

## Как помочь проекту

[English](#contributing-to-yuphy-ide)

Можно [сообщить об ошибке](../.github/ISSUE_TEMPLATE/bug_report.md) или [предложить функцию](../.github/ISSUE_TEMPLATE/feature_request.md) на русском или английском. Шаблон можно заполнить у себя, собирать программу для этого не нужно. Уберите личные данные и секреты из текста, журналов и снимков экрана.

О проблемах безопасности сообщайте [по закрытому каналу](../SECURITY.md#как-сообщить-о-проблеме).

### Запуск на компьютере

Понадобятся Git, JDK 21 и Node.js версии 18 или новее с npm. В репозитории уже есть скрипты запуска Gradle. В Windows установите Git for Windows с Git Bash. При первой сборке Gradle загрузит зависимости.

Из корня репозитория один раз установите инструменты форматирования и запустите программу.

**Windows PowerShell**

```powershell
npm.cmd install
.\gradlew.bat run
```

**macOS, Linux или Git Bash**

```sh
npm install
./gradlew run
```

Закройте окно, чтобы команда завершилась. В следующих примерах для PowerShell тоже используйте `npm.cmd` и `.\gradlew.bat`. Если не удаётся загрузить зависимость, загляните в раздел [«Если не получилось»](../README.md#если-не-получилось).

### Как внести изменение

Сохраняйте [указание автора](../NOTICE.md) при распространении оригинального кода, ресурсов или документации проекта. При разделении файла перенесите ссылку на уведомление во все файлы, где остались исходные материалы. Свой вклад можно подписать отдельно.

Сначала прочитайте [о проекте](CONTEXT.md) и [правила репозитория](../AGENTS.md). В [описании архитектуры](ARCHITECTURE.ru.md) найдите нужный пакет и примеры похожих изменений. Для каждой задачи создайте отдельную ветку. Разделите перестройку кода и новую функцию на разные коммиты.

- **Тексты.** Пишите оба перевода рядом. В Kotlin используйте `tr("Save", "Сохранить")`, в Java — `Lang.t("Save", "Сохранить")`. Для чисел подходит `count(n, "file", "files", "файл", "файла", "файлов")`.
- **Тесты.** Добавьте тест на новое поведение. При исправлении ошибки сначала воспроизведите её тестом, который падает без исправления. Сохраните все существующие проверки.
- **Документация.** После каждой задачи, включая правки документации и CI, обновите обе языковые части [README](../README.md). При изменении устройства программы поправьте описание архитектуры [на русском](ARCHITECTURE.ru.md) и [на английском](ARCHITECTURE.md). Найдите раздел по [оглавлению контекста](CONTEXT.md) и запишите там важное решение и его причину.

Заранее согласуйте с владельцем новую библиотеку, внешний адрес, расширение прав агента, изменение обещаний пользователю или удаление существующей функции.

### Как подключить тест

В `src/test/java` или `src/test/kotlin` поместите тест в тот же пакет, что и проверяемый код. Добавьте проверку с именем через `test(…)`. Если создали новую группу тестов, импортируйте её в соответствующий файл запуска и вызовите из `main` до очистки ресурсов и `TestRun.finish()`. Стандартная задача Gradle `test` отключена.

| Часть программы | Пример | Файл запуска и вызов | Запуск этой группы |
| --- | --- | --- | --- |
| Движок на Java | [EffortsTest.java](../src/test/java/yuphy/engine/llm/EffortsTest.java) | [EngineTests.java](../src/test/java/yuphy/engine/EngineTests.java) вызывает `EffortsTest.run()` | `./gradlew engineTest` |
| Приложение на Kotlin | [TaskTokensTests.kt](../src/test/kotlin/yuphy/desktop/domain/team/TaskTokensTests.kt) | [DesktopTests.kt](../src/test/kotlin/yuphy/desktop/DesktopTests.kt) вызывает `taskTokensTests()` | `./gradlew desktopTest` |

Для проверки запросов есть [FakeProvider](../src/test/java/yuphy/engine/testing/FakeProvider.java) и [FakeMcp](../src/test/java/yuphy/engine/testing/FakeMcp.java). Настоящие ключи и серверы не нужны. Если тесту приложения нужен проект, передайте ему общий [Bench](../src/test/kotlin/yuphy/desktop/testing/Bench.kt) до вызова `bench.close()`. Найдите имя нового теста в выводе команды.

### Перед проверкой

```sh
npm run format
npm run format:check
./gradlew selfTest
```

`format` форматирует исходники Java и Kotlin. `format:check` только проверяет их. `selfTest` запускает обе группы тестов вместе с проверками правил репозитория. [Сборка на GitHub](../.github/workflows/build.yml) также проверяет, открывается ли окно собранной программы на Windows, macOS и Linux.

Чтобы повторить шаги CI локально на любой из трёх платформ, выполните `./gradlew testClasses`, затем `./gradlew selfTest -PparallelDesktop=true`. Для одновременного выполнения нужны хотя бы два рабочих потока Gradle. В журнале видны длительность каждого набора и проверки от пяти секунд с меткой `slow`. Сравнивайте оба шага на одном типе машины. Время в очереди учитывайте отдельно.

Каждый запрос на слияние проходит полную проверку. Новый коммит отменяет предыдущие запуски для того же запроса. После слияния в `main` или `master` задание **plan** даёт ссылку на успешный запуск, если совпали оба родительских коммита, дерево файлов и все обязательные шаги. Иначе все проверки идут заново. Прямые коммиты, слияния через squash и ручные запуски проходят полную проверку. Для повторной сборки без публикации выберите **Actions → build → Run workflow**.

Выпуск возможен только при отправке тега `v*`. Если проверка подтверждена тем же способом, GitHub пропускает повторные `format:check` и `selfTest`. Сборка пакетов, запуск программы на каждой системе, проверка архивов и контрольных сумм текущей сборки обязательны всегда.

Если меняли окно, выполните `./gradlew run` и посмотрите на изменённый экран на обоих языках в обеих темах. В [шаблоне запроса на слияние](../.github/PULL_REQUEST_TEMPLATE.md) укажите, что проверили, что не прошло и что пропустили. Если в Windows тест `paths outside the project` упал на `Files.createSymbolicLink` из-за нехватки прав на создание символьных ссылок, укажите это в отчёте.

Задачи на GitHub создаёт владелец. Публикацию изменений и выпуск версий он проводит отдельно.
