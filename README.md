# Nexo File

<p align="center">
  <img src="docs/screenshots/home.png" alt="Nexo File Logo" width="120"/>
</p>
<h3 align="center">A high-performance, feature-rich modern Android file manager powered by Kotlin and Native C++.</h3>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-green"/>
  <img src="https://img.shields.io/badge/Language-Kotlin%20%2F%20C++-blue"/>
  <img src="https://img.shields.io/badge/License-MIT-yellow"/>
  <img src="https://img.shields.io/badge/Version-v2.6.2-success"/>
</p>

<p align="center">
  <a href="#-overview">Overview</a> •
  <a href="#-features">Features</a> •
  <a href="#-screenshots">Screenshots</a> •
  <a href="#-architecture">Architecture</a> •
  <a href="#-installation">Installation</a> •
  <a href="#-development">Development</a>
</p>

---

## 📖 Overview

**Nexo File** is a professional-grade Android file manager designed to deliver exceptional performance, advanced storage analysis, local network file sharing, and robust security. By combining Kotlin/Jetpack Compose with native C++ acceleration via Android NDK (`libnexo_native.so`), Nexo File handles massive storage indices (100k+ files) with lightning speed and minimal memory footprint.

The project focuses on:
- High performance and native C++ optimization for recursive directory stats and hashing.
- Clean, modular feature-oriented architecture.
- Modern Material Design 3 user interface with dark/light theme support.
- Reliability, privacy, and extensive file format support (.md, .jks, archives, media).

## ✨ Features

- **Quick Access & Categorization** – Instant filtering for Downloads, Images, Videos, Audio, Documents, Archives, and APKs.
- **Power Tools** – Built-in Storage Analyzer with C++ native stats engine, Wi-Fi Transfer server, and LAN/Cloud integration.
- **Security & Vault** – PIN lock, biometric authentication, recovery security questions, and encrypted file vault.
- **Advanced File Operations** – Multi-format archive management (ZIP, 7z, TAR), batch operations, file hashing, and integrity checks.
- **Shizuku & Root Support** – Advanced system access capabilities for managing protected directories.
- **Recent Files & Pinned Folders** – Quick bookmarking and history tracking for efficient workflow.

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshots/home.png" width="240" alt="Home Screen"/>
  <img src="docs/screenshots/detail.png" width="240" alt="Browse Screen"/>
  <img src="docs/screenshots/settings.png" width="240" alt="Settings Screen"/>
</p>

## 🛠️ Technology Stack

| Component | Technology |
|---|---|
| Language | Kotlin, C++ (NDK / JNI) |
| UI | Jetpack Compose (Material 3) |
| Architecture | MVVM + Feature-oriented modularization |
| Database | Room / Local Indexing Engine |
| Native Core | C++ directory scanner & hasher (`libnexo_native.so`) |
| Async Processing | Kotlin Coroutines & Flows |
| Build System | Gradle (Kotlin DSL) |
| Minimum SDK | API 26 (Android 8.0+) |

## 🏗️ Architecture

The project follows a modular, feature-oriented architecture with clean separation of presentation, domain, data, and native infrastructure.

```
app/
├── src/main/java/com/example/       # Main entry points, ViewModels, Services
native/
├── src/main/cpp/                    # C++ native core (dir_scanner, hasher, nexo_native)
├── src/main/java/com/nexo/filemanager/nativecore/ # JNI wrapper
feature-home/                        # Home screen & widgets
feature-browse/                      # File browsing, rich viewers & dialogs
feature-settings/                    # Settings, security & vault
fileaccess/                          # Storage managers, Wi-Fi transfer, App inventory
core/                                # Shared models, formatters & utilities
designsystem/                        # M3 theme, components & icons
```

Architecture principles:
- Separation of concerns across feature modules.
- Single source of truth with immutable state flows.
- CPU-intensive recursive scans and hashing offloaded to native C++ threads.
- Zero blocking on the main UI thread.

## 📋 Requirements

- Android Studio Koala / Ladybug or newer.
- JDK 17 or compatible.
- Android SDK with NDK and CMake support for compiling native C++ components.
- Gradle compatible with project configuration.

## 🚀 Installation

### Clone repository

```bash
git clone https://github.com/thanhann224/nexo-file.git
cd nexo-file
```

### Build Debug APK

```bash
./gradlew assembleDebug
```

### Build Release APK

```bash
./gradlew assembleRelease
```

## ⚙️ Configuration

No external API keys or cloud credentials are required for standard local operation. For custom builds or optional integrations:

```env
# Optional environment variables
DEBUG_MODE=true
```

Security: Never commit private keystores (`.jks`), passwords, or signing credentials to public repositories.

## 🧪 Development

Development guidelines:
- Follow the existing feature-oriented architecture and coding conventions.
- Keep changes focused and minimal.
- Avoid unnecessary dependencies.
- Verify native library loading and JNI method bindings when modifying C++ components.
- Run `compile_applet` to verify builds before submitting.

## 🗺️ Roadmap

- [x] Initial project structure and M3 design system.
- [x] Native C++ directory scanner and storage analyzer.
- [x] Security Vault, PIN lock, and recovery questions.
- [x] Wi-Fi file transfer and LAN network support.
- [ ] Advanced cloud storage integrations (WebDAV, SFTP).
- [ ] Enhanced code modularization and automated tests.

## 🤝 Contributing

Contributions are welcome.

1. Fork the repository.
2. Create a feature branch (`git checkout -b feature/amazing-feature`).
3. Commit your changes (`git commit -m 'Add amazing feature'`).
4. Push to the branch (`git origin push feature/amazing-feature`).
5. Submit a Pull Request.

Please ensure your changes follow the project's architecture and coding standards.

## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## 👨‍💻 Author

**Nguyen Thanh An**

- GitHub: [@thanhann224](https://github.com/thanhann224)
- Email: thanhann224@gmail.com

⭐ Support

If you find this project useful, consider giving it a star on GitHub.

---

<p align="center">
  Made with ❤️ by Nguyen Thanh An
</p>
