<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" width="96" height="96" alt="KaraNavi Logo" />
  <h1>KaraNavi</h1>
  <p>专为 <strong>Bilibili收藏夹点歌与TV投屏</strong> 打造的 Android 伴侣应用</p>
  <p>
    <a href="https://github.com/HammerKale/KaraNavi/releases/latest"><img src="https://img.shields.io/github/v/release/HammerKale/KaraNavi?display_name=tag&color=FF6699&label=Release" alt="Latest Release" /></a>
    <img src="https://img.shields.io/badge/Android-7.0%2B-00AEEC" alt="Android 7.0+" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-CC%20BY--NC%204.0-FFB800" alt="License" /></a>
  </p>
</div>

作者是重度投屏K歌爱好者，但是面对收藏夹里几百个歌名/歌手格式、原唱/伴奏顺序各异的卡拉OK视频点歌的时候总是很头疼。就算善用搜索功能，还是解决不了多分P合集视频选具体一首时的繁琐操作。

本项目就解决这个问题，整理杂乱的Bilibili卡拉OK收藏夹，让投屏K歌的体验贴近原生KTV点歌。

本项目代码100%由Gemini 3.8 Flash/Gemini 4 Hydrogen/Gemini 4 Neon产出。

## 下载与安装

- **系统要求**：Android 7.0（API 24）及以上。
- **直接安装**：前往 [Releases 页面](https://github.com/HammerKale/KaraNavi/releases) 下载最新签名版 `KaraNavi-v*.apk` 安装即可。
- **自行构建**：克隆仓库后使用 JDK 17 运行 `./gradlew assembleDebug`（或配置根目录 `keystore.properties` 后运行 `./gradlew assembleRelease`）。

---

## 核心功能

- **KaraNavi 点歌台**
  - 提供 **点歌 / 分类 / 歌单 / 点歌历史** 四个功能页面，支持语种筛选、排序、收藏、随机点歌、批量编辑、分类合并/重命名、回收站屏蔽与恢复、双向移出 Bilibili 收藏夹。
- **双音轨分P识别与多模式投屏**
  - 自动识别同一视频中的「原唱 / 伴奏（On Vocal / Off Vocal）」分P并合并为单条曲目卡片，支持点选指定分P投屏。
  - **DLNA 投屏**：自动扫描局域网电视/投屏接收器并直投音视频流，支持偏好画质（自动 / 720P / 360P）与投屏暂停/继续控制。
  - **跳转 Bilibili 客户端**：支持一键唤起客户端对应视频分P。
- **站内直搜 Bilibili 伴奏**
  - 在点歌页搜索本地曲库无满意结果时，可直接检索Bilibili伴奏稿件，自动补全伴奏关键词，支持分P预览、直接投屏或一键收藏进本人收藏夹并同步入库。
- **多收藏夹管理与增量同步**
  - 支持扫码/本机授权登录 Bilibili 账号并勾选导入自己创建的（含私密）或订阅的收藏夹，也支持直接通过链接或数字 ID 手动添加公开收藏夹。
  - 支持增量同步自动比对收藏夹变更，已失效或取消收藏的视频自动进入待确认队列，防止误删本地标注。
  - 支持单收藏夹独立管理与「全部收藏夹」汇总浏览。
- **三层曲目清洗与分类管线**
  1. **内置曲库精准匹配**：内置偶像大师系列歌曲数据库，命中时自动提取规范歌名、声优与分支分类树。后续预计加入导入自定义数据库功能。
  2. **AI 自动清洗与 AI 手动清洗**：
     - **AI 自动清洗**：支持接入任意 OpenAI 兼容接口，支持连通性检测、在线拉取模型列表与基于本地缓存一键重新清洗；
     - **AI 手动清洗**：无需配置 API Key，手动导出提示词给外部 AI 对话后，将返回的 JSON 粘贴或通过文件回填即可。
  3. **本地规则兜底**：离线自动剥离 NicoKara / BiliKara 等噪声词缀并推断语种与分类。
- **数据本地备份和恢复**
  - 支持导出JSON备份，完整保留歌曲条目信息、分类、收藏、自建歌单与点歌历史。

---

## 项目结构

```text
app/
├── src/main/
│   ├── assets/                 # 内置歌曲数据库CSV
│   ├── java/com/karanavi/app/
│   │   ├── cast/               # 局域网 DLNA 设备发现与投屏控制
│   │   ├── data/               # Bilibili/AI 接口、WBI 签名、Room 数据库与仓库层
│   │   ├── domain/             # 曲名/歌手提取、分类匹配、双音轨识别、去重与同步管线
│   │   ├── service/            # 前台后台同步服务
│   │   └── ui/                 # Jetpack Compose 页面与通用组件
│   └── res/                    # 应用图标、主题与字符串资源
├── src/test/                   # 本地 JVM 单元测试
└── src/androidTest/            # Compose UI 仪器测试
```

### 主要技术栈

- **语言与构建**：Kotlin `2.3.20`、Android Gradle Plugin `9.0.1`、JDK `17`
- **Android UI**：Jetpack Compose（BOM `2026.03.01`）、Material 3、Navigation 3
- **本地存储**：Room `2.7.0`（KSP）、`SharedPreferences`
- **网络与序列化**：Retrofit `2.11.0`、OkHttp `4.12.0`、`kotlinx-serialization-json` `1.8.0`
- **图片与二维码**：Coil `2.7.0`、ZXing Core `3.5.3`

---

## 隐私与安全说明

- Bilibili 登录凭据（Cookie）与第三方大模型 API Key 仅保存在本机应用私有存储中，不会上传至任何第三方服务器。
- HTTP 调试日志默认关闭，且仅记录基础请求行（不输出 Cookie 或 Authorization 请求头）。

---

## 数据来源与致谢

本项目内置的偶像大师歌曲数据库位于：

- `app/src/main/assets/idolmaster_songs.csv`
- `app/src/main/assets/idolmaster_cv.csv`

上述表格基于社区公开资料整理校对，仅供学习、研究与个人曲库检索使用。原曲目、角色及企划相关权利均归原版权方及原始整理者所有。

---

## 免责声明

- 本项目仅供个人学习交流与家庭点歌娱乐使用，所有网络请求均由用户设备直接发起至对应官方接口或用户自行配置的兼容模型接口。
- 请合理控制使用频率并遵守目标平台的用户协议；第三方接口结构或风控策略可能随时变更，本项目不对外部接口的长期可用性做任何保证。

---

## 开源协议

本项目采用 [CC BY-NC 4.0](LICENSE) 授权，详情也可参阅 [Creative Commons 官方说明](https://creativecommons.org/licenses/by-nc/4.0/deed.zh-hans)。
