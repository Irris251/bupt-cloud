# 邮云 · BUPT Cloud

**本软件100%产自vibe coding**

专为大都邮电大学（）学生设计的轻量级原生 Android 客户端，采用简洁的 **MIUIX (HyperOS)** 风格界面与全本地存储架构，集成课表查看、云邮教学空间作业查看/提交、联动空教室查询、课堂二维码签到与个人日程待办管理。

> **纯本地运行**：所有学号密码、会话凭据、课表缓存、个人待办与日程全部加密或存储于本机设备（`AndroidKeyStore` + 本地 SQLite），不接入任何第三方云服务、埋点统计或远程更新接口。

**只是想做一个用着顺手，界面极简，功能刚刚够用的软件。** *FK企微*

<p align="center"><img src="./docs/Screenshot_2026-11-27-15-19-08-14_560a9f65f78df3..jpg" alt="效果演示" width="15%"</p> />

---

## 核心功能

- **今日看板**
  - 自动高亮当前正在上或即将开始的课程，展示距上课/下课剩余分钟数。
  - 聚合今日课程、本地日程、个人待办（按最早截止优先排序）及云邮未完成待办。
  - 提供「扫码签到」「空教室」快捷入口。

- **移动教务课表**
  - 对接北邮移动教务（`jwglweixin.bupt.edu.cn`）拉取完整学期课表。
  - 支持左右滑动顺滑切换周次（含方向轴锁定防上下误触与切换震动反馈），也可点击顶部箭头快速跳转或一键返回本周。
  - 紧凑展示课程名称与教室缩写（如 `教综`、`教三`），点击课程卡片可直接联动查询该课后的空教室。

- **云邮教学空间**
  - 通过统一身份认证（`auth.bupt.edu.cn`，支持图形验证码弹窗）同步课程列表与未完成作业/问卷/测验。
  - 查看题目要求与附件预览，支持富文本作答、多文件选择上传及重新提交。

- **联动空教室**
  - 一键切换**沙河校区** / **西土城校区**，自动识别课表常驻校区并生成「今日空档」快捷筛选条。
  - 支持按 1–14 节次、教学楼、座位数（`50+` / `100+` / `150+`）及教室关键字实时筛选。

- **课堂二维码签到**
  - 基于 CameraX + 纯 Java ZXing 的全屏极简扫码界面，不引入 Google Play Services。
  - 支持双指捏合平滑变焦、点击对焦与手电筒开关（？），兼容云邮标准 `checkwork|...` 二维码直连签到并记录本地签到日志。

- **本地待办与校历日程**
  - 统一 MIUIX 底部弹出式编辑器：支持 `DatePicker` / `TimePicker`、快捷日期（今天/明天/后天）、快捷时长（30 分钟/1 小时/2 小时）、事件颜色标签、重复规则（单次/每日/工作日/休息日/每周/每月/间隔 N 天）及本地 `AlarmManager` 准点通知提醒。
  - 日程月历结合北邮校历与法定节假日以浅蓝底色高亮显示假期、冬寒假与春季开学日。
  - 支持通过系统文件选择器（SAF）纯本地导出/导入 JSON 备份（自动排除敏感账号密码与令牌）。

---

## 技术特点与体积极致优化

- **技术栈**：Kotlin + Jetpack Compose + Material 3 + Coroutines + CameraX + ZXing Core。
- **零重型网络/数据库三方库**：纯原生 `HttpURLConnection`（内置 CookieJar、流式 Multipart 上传与 GZIP/Deflate 自动解压）与 `SQLiteOpenHelper`。
- **启动与体积**：最小化 `Application` 惰性初始化，`minSdk = 26` / `targetSdk = 35`，配合 R8 Full Mode 与矢量自定义图标，Release APK 体积约 **2.4 MB**。

---

## 本地安全机制

| 数据类型 | 存储位置 | 保护方式 |
| --- | --- | --- |
| 教务 / 统一认证账号密码及 Token | 私有 `SharedPreferences` | `AndroidKeyStore` AES-256-GCM 硬件级加密 |
| 课表、待办、日程、签到记录 | 本地 `bupt_cloud_local.db` | 应用私有沙盒目录，`allowBackup="false"` 禁止云备份 |
| 网络通信 | 仅 HTTPS（`cleartextTrafficPermitted="false"`） | 仅直连北邮官方域名与高教云邮接口 |

---

## 本地构建指南

### 环境要求
- JDK 17
- Android SDK Platform 35 / Build-Tools 35.0.0

### 常用命令

```bash
# 运行全部本地离线单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug

# 构建混淆压缩后的 Release APK（未配置签名环境时需指定 keystore，见下）
./gradlew assembleRelease
```

如需使用自有签名证书打包 Release APK，可通过环境变量注入签名信息：

```bash
export RELEASE_STORE_FILE=/path/to/your-release.jks
export RELEASE_STORE_PASSWORD=your_store_password
export RELEASE_KEY_ALIAS=your_alias
export RELEASE_KEY_PASSWORD=your_key_password
./gradlew assembleRelease
```

---

## 分支说明

- `main`：主分支（稳定日常版，聚焦课表、云邮、空教室、扫码签到与日程待办）。
- `archive/wanxiao-keychain`：历史归档分支，保留早期对完美校园 v4 账号登录与 cURL 门禁抓包导入的实验性整合代码。

---

## 参考与致谢

- [Windy-Dance/campus-api](https://github.com/Windy-Dance/campus-api) — 北邮校务与移动教务接口参考
- [Mutsum1-WY/MU-WORKBENCH](https://github.com/Mutsum1-WY/MU-WORKBENCH) — 纯离线个人工作台与课堂签到设计灵感

---

## 免责声明

本项目为北京邮电大学学生开发的**非官方开源客户端**，仅用于在本地便捷访问学校已提供的教务与教学服务，与学校官方无从属关系。请遵守学校网络与信息安全管理规定，勿用于高频自动化抓取或未授权用途。

## License

基于 [MIT License](LICENSE) 开源。
