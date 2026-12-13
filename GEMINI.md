# 项目规则与打包记忆（bupt-cloud）

- **Release APK 命名规则**：打包 Release 安装包时，输出文件名统一设为 `release-v<versionName>-universal.apk`（例如版本号 `1.3.0` 对应 `release-v1.3.0-universal.apk`），已在 `app/build.gradle.kts` 中配置自动生成。
- **架构与隐私约束**：保持 100% 本地运行（无第三方云端统计、无 Google Play Services）、仅 HTTPS 通信（`cleartextTrafficPermitted="false"`）、不硬编码或提交任何用户账号密码与签名私钥。
- **设计语言**：保持原生 MIUIX（HyperOS）轻量简洁风格。
- **项目交接文档**：新对话接手项目时，优先阅读根目录 [HANDOFF.md](HANDOFF.md) 获取完整模块清单、接口踩坑记录、缓存策略与构建命令。
