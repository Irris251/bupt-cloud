# 项目交接文档（bupt-cloud / 邮云）

本文件用于让新开对话快速接手 **邮云 (`cn.edu.bupt.cloud`)** Android 客户端项目，涵盖当前状态、代码结构、接口协议、缓存与通知设计、设计规范及本地构建方式。

---

## 1. 项目概览与当前版本

- **项目路径**：`/home/irris/workspace/bupt-cloud`
- **GitHub 仓库**：`git@github.com:Irris251/bupt-cloud.git`
- **主分支**：`main`（同步基线 `966ebae`，已合入 PR #1 与 PR #2）；另有历史归档分支 `archive/wanxiao-keychain`（`229af5f`，保留早期完美校园门禁实验代码）
- **当前版本**：`versionName = "1.3.2"`、`versionCode = 10302`（见 `app/build.gradle.kts`）
- **Release 产物**：`app/build/outputs/apk/release/release-v1.3.2-universal.apk`（约 **2.6 MB**，v2/v3 签名）
- **离线单元测试**：9 个测试类，共 **32 passed, 1 skipped (`LiveBuptSmokeTest`), 0 failed**
- **硬性约束**（同步记录在 `GEMINI.md`）：
  - **100% 纯本地运行**：无第三方云服务、无埋点统计、无 Google Play Services。
  - **仅 HTTPS 通信**：`cleartextTrafficPermitted="false"`，不硬编码或提交任何用户账号密码与签名私钥。
  - **UI 风格**：轻量简洁的原生 **MIUIX (HyperOS)** 视觉风格（全胶囊搜索框 `MiuixSearchBar`、无边框 16dp 圆角卡片 `HairlineCard`、滚轮时间选择器 `MiuixTimeWheelPicker`、自定义日历弹窗 `MiuixDatePickerDialog`）。
  - **Release 命名规则**：`release-v<versionName>-universal.apk`（已在 `app/build.gradle.kts` 自动配置）。
  - **文案规范**：UI 文案、注释与文档均避免使用 `xxx · xxx` 形式的中点拼接。

---

## 2. 技术栈与核心目录结构

- **技术栈**：Kotlin + Jetpack Compose (`compose-bom:2024.12.01`) + Material 3 + Coroutines + CameraX + ZXing Core；`minSdk = 26`，`compileSdk = 35`，`targetSdk = 35`；零重型三方网络/ORM 库，全部基于原生 `HttpURLConnection` 与 `SQLiteOpenHelper`。
- **源码清单（`app/src/main/java/cn/edu/bupt/cloud/`）**：

| 模块 | 文件 | 职责 |
| --- | --- | --- |
| 入口 | `BuptCloudApplication.kt`、`MainActivity.kt` | 最小化启动、Edge-to-Edge 与 SplashScreen |
| 核心基础设施 (`core/`) | `HttpClient.kt` | 原生 HTTP 客户端、`HostCookieJar`、GZIP/Deflate 解压、Multipart 流式上传 |
| | `LocalDatabase.kt` | SQLite (`DB_VERSION = 2`)，存储课表、云邮待办/课程、本地待办/日程、签到日志及 `kv_meta` 持久化缓存 |
| | `SecureVault.kt` | `AndroidKeyStore` AES-256-GCM 加密保存教务与统一认证凭据及 Token |
| | `ReminderScheduler.kt` | 本地闹钟提醒、`ReminderReceiver`（含重复待办自动续排）、`ReminderBootReceiver`（开机/改时区/权限变更重排）与权限自检 |
| | `LocalBackup.kt` | 纯本地 JSON 备份导入/导出（自动排除敏感账号密码与令牌） |
| 领域逻辑 (`domain/`) | `Models.kt` | 全部领域数据模型（课表、空教室、云邮作业/详情、本地待办/日程、宿舍楼/电费、成绩/考试） |
| | `SchedulePlanner.kt` | 当前周计算、今日课程高亮、扫屏时间指针位置、空教室筛选与课后空档推断 |
| | `TodoRecurrence.kt` | 7 种重复规则判定、最早截止排序、`nextTriggerDateTime` 下次闹钟计算 |
| | `CampusCalendar.kt` | 北邮校历（法定节假日、寒假与春季开学日标注） |
| 网络协议 (`network/`) | `JwglMobileClient.kt` | 移动教务 (`jwglweixin.bupt.edu.cn/bjyddx`)：课表、空教室、成绩单、移动考试安排 |
| | `JwglWebClient.kt` | 本科教务网 (`jwgl.bupt.edu.cn/jsxsd/xsks/xsksap_list`) 考试安排回退（LayUI JSON + HTML 表格，校外需校园网/VPN） |
| | `UcloudClient.kt` | CAS (`auth.bupt.edu.cn`) + 云邮 (`apiucloud.bupt.edu.cn`)：登录（含图形验证码）、未完成/已提交作业、`0 分` 与 `未批改` 区分、精确截止倒计时（支持纯日期自然日与小时分钟格式）、详情/预览/上传/提交、课堂 `checkwork` 二维码签到 |
| | `ElectricityClient.kt` | 双平台电费客户端：沙河直连 `shgyfk.bupt.edu.cn/APIXCX`（免登录），西土城走 `app.bupt.edu.cn/buptdf`（CAS 登录） |
| 状态与壳 (`ui/`) | `MainViewModel.kt` | 单一状态流 `AppUiState`、全部业务协程、缓存协调与本地持久化 |
| | `BuptCloudApp.kt` | 底部 5 标签导航（**今日 → 课表 → 云邮 → 日程 → 工具**）与全局浮层动画 |
| 通用组件 (`ui/components/`) | `CommonUi.kt` | `HairlineCard`、`SegmentedTabs`、`FilterChip`、`MiuixSwitch`、`MiuixSearchBar` |
| | `MiuixPickers.kt` | HyperOS 闹钟风格竖向循环滚轮 `MiuixTimeWheelPicker`、`MiuixTimeWheelDialog` 与自定义滑动日历 `MiuixDatePickerDialog` |
| | `AttachmentInlinePreview.kt` | 作业附件就地展开预览（Bitmap 图片、PdfRenderer 分页、文本代码、WebView）+ **30 MB 磁盘 LRU 缓存** |
| | `EmbeddedWebView.kt` | 通用内嵌 WebView（支持 CAS 自动填表登录、支付 Scheme 唤起、文件选择） |
| | `Haptics.kt`、`AppIcons.kt` | 全局可控的 4 档短促清脆震动（不使用 `USAGE_TOUCH`）与纯矢量图标 |
| 页面 (`ui/screens/`) | `TodayScreen.kt` | 今日看板、全宽放大版「扫码签到」按钮、课程结束后隐藏今日课表、公用 `UnsubmittedHomeworkCard` 连续渐变倒计时卡片与当日个人待办倒计时 |
| | `TimetableScreen.kt` | 左右滑动切周 `HorizontalPager`、实时下滑红色时间指针、点课联动空教室 |
| | `UcloudScreen.kt` | 胶囊搜索框、课程筛选栏、下拉刷新、`0 分`/`未批改` 区分、复用 `UnsubmittedHomeworkCard` 渐变倒计时、全屏作业详情与内嵌预览 |
| | `PlannerScreen.kt` | 待办清单、紧凑左右滑动月历（按 `selectedDate` 传入 `LocalTodoRow` 避免跨日误显当日倒计时）、左滑全屏新建/编辑待办与日程页 |
| | `CampusScreen.kt` | 2x2 工具箱总览 + 空教室查询（滑动列表自动折叠上方筛选区、下拉刷新） |
| | `ElectricityScreen.kt` | 固定置顶「我的宿舍」绑定卡片、双列分区绑定弹窗（覆盖双校区 28 栋楼，支持软键盘滚动适配）、全楼层自动探测、进入页自动查询（120 秒节流）与失败重试、按校区分流官方充值网页 |
| | `ExamScreen.kt` | 考试安排与历年成绩单（本地缓存优先 + 缓存时间状态说明条） |
| | `UcloudWebScreen.kt`、`QrScannerScreen.kt`、`SettingsSheet.kt` | 云邮网页版、CameraX+ZXing 极简扫码页、账号/震动/通知自测/备份设置页 |

---

## 3. 关键接口协议与踩坑记录（避免新对话重复踩坑）

1. **沙河宿舍电费已从 `app.bupt.edu.cn/buptdf` 拆分**
   - `app.bupt.edu.cn/buptdf` 对沙河 (`areaid=2`) 会返回上游 PHP cURL 报错 `e=1, m="7："`。
   - **沙河校区**现在独立直连 `https://shgyfk.bupt.edu.cn/APIXCX`（官方 H5 入口：`https://shgyfk.bupt.edu.cn/h5/bindroom`），使用内置 H5 签名令牌（`POST /app/xcx/login`），**无需 CAS 登录**。
   - 全部 17 栋沙河公寓真实 15 位 `buildingID` 已校验写入 `ElectricityClient.kt`（注意：**雁西园 1–6 号楼服务端 `buildingID` 非顺序编号**，且楼层名为中文 `一层`–`十层`，已由 `normalizeFloorKey` 兼容）。
   - **西土城校区**保持使用 `https://app.bupt.edu.cn/buptdf/wap/default`（CAS 登录）与 `/chong` 充值页。

2. **云邮批改状态与 `0 分` / `未批改` 区分**
   - 云邮前端标准状态码：`assignmentStatus == 99`（未提交）、`0`（已提交未批改）、`1`（已批改）、`2`（已驳回）。
   - `status == 0` 时服务端常返回默认 `assignmentScore = 0`，因此**必须仅在 `status == 1` 时读取分数**，确保真实 `0 分`（红色）与 `未批改`（灰色）严格区分。

3. **Android 13+ / HyperOS 震动反馈**
   - 不要使用 `VibrationAttributes.USAGE_TOUCH`（系统关闭触控反馈时会被静默吞掉），也不要使用过弱的 `PRIMITIVE_TICK`；当前 `Haptics.kt` 直接调用 `vib.vibrate(createOneShot(10–13ms, 95–135))` 并受设置项 `haptics_enabled` 全局开关控制。

4. **本地通知与后台提醒**
   - 已补齐 Android 13+ `POST_NOTIFICATIONS` 动态申请、Android 12+ 精确闹钟引导、设置页测试通知、`ReminderBootReceiver`（开机/升级/时区/精确闹钟授权变更重排）以及重复待办触发后通过 `goAsync()` 自动续排下一次闹钟。

---

## 4. 缓存与刷新策略总览

| 模块 | 缓存策略 | 刷新触发时机 |
| --- | --- | --- |
| **云邮未完成作业** | SQLite 持久化（`ucloud_todos`） | **每次冷启动打开应用**后台静默强制刷新一次；云邮页下拉手动刷新；提交作业后刷新（确保绝不漏掉老师新布置的作业） |
| **云邮已提交作业** | SQLite 持久化（含 `submit_time`、`score`） | 随云邮同步更新；对服务端确认仍为 `status == 1` 且本地已有分数与提交时间的老作业直接复用，跳过重复 `submit-view` 请求 |
| **云邮作业详情** | `kv_meta` 持久化最近 40 条（`ucloud_detail_cache`） | 点开作业先秒开缓存，同时后台必刷一次最新内容覆盖 |
| **云邮附件预览** | `cacheDir/preview_cache` 30 MB 磁盘 LRU（按 `SHA-256(resourceId)` 索引） | 二次展开图片/PDF/文本免网络秒开；点「外部打开」按需获取新鲜预览链接；清除本地数据时一并删除 |
| **空教室查询** | `kv_meta` 按「日期 + 校区」分两份当日缓存（跨零点失效，TTL 1 小时） | 进入或切换校区时 1 小时内秒开当日缓存，超 1 小时先显缓存再后台更新；列表支持下拉强刷 |
| **成绩与考试安排** | `kv_meta` 持久化缓存 + 页面顶部缓存时间说明条 | 仅本地无缓存时首次自动拉取；有缓存时不自动请求，点击右上角「同步」刷新；校外拉取考试失败时保留旧考试缓存 |
| **宿舍电费** | `kv_meta` 记住已绑定校区/楼栋/房间及余额（`elec_last_info`），不再使用旧版手动楼层字段 | 进入页面或统一认证登录态更新时自动查询（距上次成功不足 120 秒自动节流）；更换宿舍、结果卡片右上角刷新或错误态「重新查询」支持立即强刷（单协程取消防竞态） |
| **移动教务课表** | SQLite 持久化（`courses` 表） | 手动点课表页「同步」或设置页重新登录时刷新 |

---

## 5. 本地构建与测试命令

```bash
export JAVA_HOME="$HOME/.local/android-toolchain/jdk-17"
export ANDROID_HOME="$HOME/.local/android-toolchain/android-sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/35.0.0:$PATH"

# 运行全部 32 项离线单元测试
./gradlew testDebugUnitTest --no-daemon

# 构建签名 Release APK（自动输出 release-v<versionName>-universal.apk）
# 本地签名证书位于 gitignored 的 _keys/release.jks，或通过环境变量 RELEASE_STORE_* 注入
./gradlew assembleRelease --no-daemon

# 校验 APK 签名与版本元信息
apksigner verify --min-sdk-version 26 --verbose app/build/outputs/apk/release/release-v1.3.2-universal.apk
aapt2 dump badging app/build/outputs/apk/release/release-v1.3.2-universal.apk | head -n 1
```
