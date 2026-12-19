<p align="center">
  <img src="docs/showcase/banner.png" alt="Solu校园 Banner" width="100%" />
</p>

<h1 align="center">Solu校园 (Solu Campus)</h1>

<p align="center">
  <strong>昆明理工大学专属 · 一体化校园生活工具</strong><br/>
  极简、无广、原生美观 —— 把 6 个高频校园 App 装进一个客户端
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white" alt="Platform Android 8.0+" />
  <img src="https://img.shields.io/badge/Language-Kotlin%202.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.0" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Version-v5.0.0-1E5EFF" alt="Version v5.0.0" />
  <img src="https://img.shields.io/badge/License-MIT-F59E0B" alt="MIT License" />
</p>

---

## 项目简介

查课表打开教务、洗澡切趣智、吹风扫星云、洗衣跳 U净、取快递翻遍拼多多 / 京东 / 顺丰，吃饭还得找校园卡……

**Solu校园** 是专为 **昆明理工大学（KMUST）** 打造的原生 Android 一体化校园工具。项目采用 **Wishdrift Cobalt（钴蓝）** 视觉体系与 **Jetpack Compose** 原生构建，全程零广告、零开屏弹窗，将 6 大高频校园服务整合进一个轻量流畅的客户端，并深度适配系统**灵动岛 / 实时活动**与桌面小组件，支持跟随系统深浅色切换及远程 OTA 持续更新。

## 核心功能

- **一屏总览与可定制首页**：打开即看下一节课、学期进度环与校园卡余额，8 大服务入口支持拖动排序与自由隐藏。
- **宿舍生活三合一**：蓝牙水表 / 云端热水直连开停与结算、智能吹风机快捷启动与付款、U净洗烘一键拉起小程序与倒计时管理。
- **昆工校园卡付款码**：统一认证直连、默认防截屏保护、48 秒自动刷新，刷码后**灵动岛实时弹出消费金额与余额**。
- **教务课表 & 桌面小组件**：支持昆工本部（呈贡）与城市学院（迎新）一键导入课表、多周次顺滑切换、课前精准闹钟提醒，搭配 2×2 / 2×4 桌面小组件抬眼即看。
- **三平台取件身份码**：聚合 **拼多多 / 京东 / 顺丰** 身份码于同一顶栏，支持本地 WebView 托管、全屏展示与扫码自动提亮。
- **多合一账单可视化**：校园卡、洗澡、吹风三端账单合一，支持折线图 / 柱状图切换与近 7 / 30 / 90 天趋势查看。
- **原生灵动岛与实时进度**：课前提醒、下课进度、**洗澡一键停水**、校园卡扣款、吹风验证码、洗烘续时全部上岛。

## 图文预览

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/showcase/01-cover.png" width="220" alt="封面 · 昆工专属" /><br/>
      <sub><b>01 · 昆工专属</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/02-home-services.png" width="220" alt="首页与服务总览" /><br/>
      <sub><b>02 · 首页与服务总览</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/03-dorm-life.png" width="220" alt="宿舍生活三合一" /><br/>
      <sub><b>03 · 宿舍生活三合一</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/04-campus-card.png" width="220" alt="昆工校园卡" /><br/>
      <sub><b>04 · 昆工校园卡</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/showcase/05-schedule-widget.png" width="220" alt="课表与桌面小组件" /><br/>
      <sub><b>05 · 课表与桌面小组件</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/06-pickup-code.png" width="220" alt="三平台取件码" /><br/>
      <sub><b>06 · 三平台取件码</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/07-bill-charts.png" width="220" alt="多合一账单可视化" /><br/>
      <sub><b>07 · 多合一账单可视化</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/showcase/08-live-island.png" width="220" alt="灵动岛与持续进化" /><br/>
      <sub><b>08 · 灵动岛与持续进化</b></sub>
    </td>
  </tr>
</table>

> *注：展示截图中的个人信息均已脱敏处理。*

## 技术栈与构建说明

### 主要技术栈

- **UI 与架构**：Kotlin `2.0.21` · Jetpack Compose（BOM `2025.06.01`）· Material 3 · ViewModel
- **网络与通信**：Retrofit `2.9.0` · OkHttp `4.12.0` · Eclipse Paho MQTT
- **扫码与安全**：CameraX `1.4.2` · ZXing Core `3.5.3`（纯 Java 轻量扫码）· AndroidX Security Crypto
- **构建配置**：AGP `8.13.2` · `compileSdk 36` · `targetSdk 36` · `minSdk 26` · `arm64-v8a` · JDK `11`

### 本地构建

```bash
# 克隆仓库
git clone https://github.com/75032511/Sulo-.git
cd Sulo-

# 构建 Debug APK
./gradlew assembleDebug
```

Windows PowerShell 下请使用 `.\gradlew.bat assembleDebug`。

### Release 签名配置（可选）

在项目根目录创建 `local.properties`（已加入 `.gitignore`，切勿提交至版本库），填入本地签名信息：

```properties
sdk.dir=<path-to-android-sdk>
KEYSTORE_FILE=<path-to-your-release.jks>
KEYSTORE_PASSWORD=<your-keystore-password>
KEY_ALIAS=<your-key-alias>
KEY_PASSWORD=<your-key-password>
```

配置完成后执行 `./gradlew assembleRelease` 即可生成已签名的 Release APK；未配置签名时将保持未签名构建，不影响 Debug 与测试任务。

## 项目结构

```text
├── app/            # Android 客户端源码、资源与单元测试
├── design/         # 设备图标等设计源素材（SVG / 说明）
├── docs/           # 更新日志、交接文档与 README 展示图文
│   └── showcase/   # 项目横幅与 8 张高清功能展示图
├── 整合工具/        # 辅助构建、校验与桥接工具脚本
├── DESIGN.md       # 视觉设计与交互规范
├── CHANGELOG.md    # 详细技术变更记录
└── LICENSE         # MIT 开源协议
```

## 开源协议与致谢

本项目基于 [MIT License](LICENSE) 开源。

开发过程中参考并受益于以下优秀开源项目，特此致谢：

- [yehu-imei/linyu](https://github.com/yehu-imei/linyu) — 趣智校园第三方客户端基础架构与蓝牙水控实现
- [ShiGuangSchedule/shiguang_warehouse](https://github.com/ShiGuangSchedule/shiguang_warehouse) — 昆明理工大学教务课表适配参考
