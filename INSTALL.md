# Installing yuphy IDE

Version 1.2.1 for Windows 10 and 11, macOS 12+ and Linux. You do not need to install Java or have administrator rights. [По-русски](INSTALL.ru.md)

| Way | Good for | What you need |
|---|---|---|
| [1. npm](#1-with-npm) | working in a terminal, any system | Node.js 18+ |
| [2. One exe](#2-one-exe-for-windows) | Windows, a double click | the file `yuphy.exe` from [the release](https://github.com/yuphyy/yuphy-ide/releases/latest) |
| [3. A script](#3-the-start-script) | no Node.js, or you want to change the code | the source code |

Everything is on the page of [the latest release](https://github.com/yuphyy/yuphy-ide/releases/latest).

## 1. With npm

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.1/yuphy-ide-1.2.1.tgz
```

Then go to the folder of your project and run:

```
yuphy .
```

| Command | What it does |
|---|---|
| `yuphy` | opens the program |
| `yuphy .` | opens the current folder as a project |
| `yuphy ~/work/shop` | opens the given folder |
| `yuphy --chat` | opens an ordinary chat, without a project |
| `yuphy --rebuild` | downloads or builds the program again |
| `yuphy --version` | shows the version |

If the program is already open, the command opens the project in the same window.

On Windows x64 and Linux x64, the first launch downloads the app and verifies its checksum. The Apple Silicon download for 1.2.1 will follow. Until then, the first launch builds the app locally on all Macs, as it does on Windows ARM64 and Linux ARM64. Allow several minutes and about 1.5 GB of disk space.

## 2. One exe for Windows

Take `yuphy.exe` from the page of [the release](https://github.com/yuphyy/yuphy-ide/releases/latest), put it wherever you like and double-click it. Nothing is installed. The first start takes a little longer: the file unpacks itself into `%LOCALAPPDATA%\yuphy`.

The file is not signed, so Windows may show a warning: “More info” → “Run anyway”. Take the file only from the page of the release or from somebody you trust.

**To build the exe yourself:**

1. Download the source code (`Source code (zip)` on the page of the release) and unpack it, for example, into `C:\yuphy`. A path with Latin letters only is safer.
2. Double-click `make-exe.bat` and wait for the word `Ready`.
3. `yuphy.exe` appears next to it. You can give it to others.

## 3. The start script

Download the source code (`Source code (zip)` on the page of the release), unpack it and run:

| System | Command |
|---|---|
| Windows | double-click `start.bat` |
| macOS | `bash start.sh` |
| Linux | `./start.sh` |

The first time the script builds the program and opens it, later it opens it at once. It needs the Internet, several minutes and about 1.5 GB of disk space.

## First setup

1. Open **Settings → Models**. Enter the address of your provider, the key and the URI of the model. The “Provider” list only fills in a known address; you can type your own.
2. Press **Check the connection**, then **Save**.
3. Open the folder of a project: `Ctrl+O`, on macOS `⌘O`.

By default every command of the agent waits for your permission. The **EN** button at the top right switches to Russian.

## Updating

Chats, settings, skills and keys stay.

- **npm:** `npm install -g` with the address of the new release. The new version is downloaded at the next start, the old one is removed.
- **exe:** replace the file.
- **Script:** delete `src` in the old folder, unpack the new archive over it and start as usual. This way no files of the old version stay, and the downloaded Java is used again.

## Coming from Digital Agent

yuphy IDE is the same program under a new name. It finds your chats, settings, skills and keys by itself, nothing has to be moved.

- **npm:** first `npm uninstall -g digital-agent`, then install yuphy IDE as [described above](#1-with-npm). The command is `yuphy` now.
- **exe:** take `yuphy.exe`, delete `DigitalAgent.exe` and the folder `%LOCALAPPDATA%\DigitalAgent`.
- **Script:** unpack the new archive into a new folder, delete the old one.

Do not delete the folder `.digital-agent` in your home folder: your chats and settings are there. The folder `.digital-agent` and the file `.digital-agent.json` in projects stay as they are too.

## Removing

1. **npm:** `npm uninstall -g yuphy-ide`. **exe or script:** delete the file or the folder with the program.
2. For the exe, delete the folder `%LOCALAPPDATA%\yuphy` as well.
3. Chats, settings, skills and the built program are in the folder `.yuphy` in your home folder, or in `.digital-agent` if you came from Digital Agent. Delete it if you do not need them any more.
4. On macOS and Linux the keys are in the password storage of the system under the name `yuphy`, older ones under `digital-agent`. Delete them there.

## If something goes wrong

**`yuphy` is not found.** Close the terminal and open a new one.

**PowerShell says that running scripts is disabled.** Add `.cmd`: `npm.cmd install -g …` and `yuphy.cmd .`, or use the ordinary command prompt.

**npm says `EACCES` (macOS, Linux).** The npm folder belongs to the administrator. Choose your own: `npm config set prefix ~/.npm-global`, and add `~/.npm-global/bin` to `PATH`.

**The build cannot reach the network.** It needs:

- `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`;
- `api.adoptium.net` and `github.com` if there is no Java from 21 to 25 on the computer.

**The Internet goes through a proxy.** Add to the file `.gradle/gradle.properties` in your home folder:

```
systemProp.https.proxyHost=proxy.example.com
systemProp.https.proxyPort=8080
```

**`yuphy IDE is open. Close it first`.** Close the program and start the build again.

**The build fails.** The reason is after the words `What went wrong`. A short path with Latin letters only, like `C:\yuphy`, helps most often.

**The window does not open.** Look at the file `.yuphy/log.txt` in your home folder. In a virtual machine or on an old video card set the variable `SKIKO_RENDER_API=SOFTWARE`.

---

powered by Abibulla Akimov
