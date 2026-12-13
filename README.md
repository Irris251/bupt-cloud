# 邮云 (BUPT Cloud)

**本软件 100% 产自 vibe coding。**

专为大都邮电大学（）学生打造的极简原生 Android 校园客户端：看课表、写/交云邮作业、课堂扫码签到、查空教室、查宿舍电费与成绩考试，打开就能用，安装包仅 **2.6 MB**。

**只是想做一个用着顺手，界面极简，功能刚刚够用的软件。** *FK企微*

> **完全本地运行，放心登录**：所有账号、课表、作业与日程都只加密保存在你自己的手机里，不经过任何第三方服务器，无广告、无埋点、无后台常驻。

---

## 界面预览

<table>
  <tr>
    <td align="center"><img src="./docs/preview-today.jpg" alt="今日看板" width="180" /><br /><sub><b>今日看板</b></sub></td>
    <td align="center"><img src="./docs/preview-timetable.jpg" alt="周课表" width="180" /><br /><sub><b>周课表</b></sub></td>
    <td align="center"><img src="./docs/preview-ucloud.jpg" alt="云邮作业" width="180" /><br /><sub><b>云邮作业</b></sub></td>
    <td align="center"><img src="./docs/preview-planner.jpg" alt="待办与校历" width="180" /><br /><sub><b>待办与校历</b></sub></td>
    <td align="center"><img src="./docs/preview-tools.jpg" alt="校园工具箱" width="180" /><br /><sub><b>校园工具箱</b></sub></td>
  </tr>
</table>

---

## 你每天会用到的功能

### 1. 今日看板与一键扫码签到
- 打开应用就能看到**今天上什么课、下节课还有多久、个人待办和近期要交的云邮作业**，今日课表上完后会自动收起，页面清爽不杂乱。
- 顶部放大版**扫码签到**入口，上课直接对准教室二维码即可签到，支持缩放、对焦与手电筒，并自动留存签到记录。

### 2. 顺手好看的周课表
- 左右滑动丝滑切换周次，支持一键回到本周，并配有可随时关闭的轻触震动反馈。
- 本周课表内置**实时时间指针**，一眼就能看出当前正处于哪一节课；点击任意课程还能直接联动查找下课后的空教室。

### 3. 云邮教学空间（查作业、看原件、交作业）
- 每次打开应用自动同步最新作业，列表顶部下拉即可随时手动刷新；支持**关键词搜索**与**按课程筛选**。
- **未提交作业**按紧急程度分色标注剩余天数（红/橙/蓝/绿），临近截止一目了然；**已提交作业**清晰展示提交时间与批改分数（严格区分 `0 分` 与 `未批改`）。
- 点进作业后，题目附件、已交文件和待上传文件均支持**就地展开预览原内容**（图片、PDF、文本代码都能直接看），也支持全屏查看与直接提交/重新提交。

### 4. 待办清单与北邮校历
- **待办清单**支持单次与多种重复周期（每日、工作日、每周、每月等），采用类似系统闹钟的**滚轮选时间**与统一风格日历，开启提醒后即使未打开应用也能到点推送通知。
- **日程月历**支持左右滑动切月，自动用浅蓝色高亮法定节假日、寒假与开学日，下方直接串联展示当天的课程、个人日程与待办。

### 5. 校园工具箱
- **空教室查询**：一键切换沙河与西土城校区，自动结合今日课表生成「今日空档」快捷筛选；向下翻看教室时上方筛选栏自动折叠，留出整屏空间看教室。
- **宿舍电费查询与充值**：自动记住上次查询的校区、楼栋与房间号。沙河校区免登录直连新版公寓平台（覆盖雁北园、雁南园、雁西园全部楼栋，标注新旧楼号对照），西土城校区直连校内电费平台，均支持内嵌官方页面一键在线充值。
- **成绩与考试安排**：查看历年成绩单（自动计算均分与学分、支持按学期筛选和搜索）以及考试周考场、座位号与倒计时；未刷新时自动读取本地缓存，随时可离线查阅。
- **云邮网页版**：内嵌云邮网页端，自动调用已保存的统一认证账号免重复输入登录。

---

## 快速上手

1. 前往本仓库右侧 **Releases** 页面下载最新安装包（`release-v*-universal.apk`）并安装。
2. 打开应用点击右上角齿轮进入「设置」：
   - 登录**教务系统**（移动教务密码）：同步课表、查空教室、查成绩与考试安排。
   - 登录**统一身份认证**：同步云邮作业、课堂扫码签到、自动登录云邮网页版与西土城电费查询。
   - *注：沙河校区宿舍电费查询与充值无需登录任何账号，打开工具页即可直接使用。*
3. 设置页同时提供**全局震动开关**、**通知权限一键检测/测试**，以及纯本地的 JSON 备份导出与导入。

---

<details>
<summary><b>开发者本地构建说明</b>（普通用户无需展开）</summary>

### 环境要求
- JDK 17
- Android SDK Platform 35 / Build-Tools 35.0.0

### 常用命令

```bash
# 运行全部本地离线单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug

# 构建 Release APK（输出至 app/build/outputs/apk/release/release-v<version>-universal.apk）
./gradlew assembleRelease
```

如需使用自有证书签名，可通过环境变量传入 keystore 信息：

```bash
export RELEASE_STORE_FILE=/path/to/your-release.jks
export RELEASE_STORE_PASSWORD=your_store_password
export RELEASE_KEY_ALIAS=your_alias
export RELEASE_KEY_PASSWORD=your_key_password
./gradlew assembleRelease
```

### 分支说明
- `main`：主分支（稳定日常版）。
- `archive/wanxiao-keychain`：历史归档分支，保留早期完美校园门禁整合实验代码。

</details>

---

## 参考与致谢

- [Windy-Dance/campus-api](https://github.com/Windy-Dance/campus-api) — 北邮校园接口协议与楼栋数据参考
- [Mutsum1-WY/MU-WORKBENCH](https://github.com/Mutsum1-WY/MU-WORKBENCH) — 本地个人工作台与课堂签到设计灵感

## 免责声明与开源协议

本项目为北京邮电大学学生开发的**非官方开源客户端**，仅用于在本地便捷访问学校已提供的校园服务，与学校官方无从属关系。请合理使用，遵守学校网络与信息安全管理规定。

基于 [MIT License](LICENSE) 开源。
