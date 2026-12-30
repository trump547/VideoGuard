除本句话以外，一切内容皆由deep seek harness完成

# 视频守卫（VideoGuard）

一个 Android 自控防沉迷工具：按 **单次连续观看**、**每日总时长**、**夜间禁用时段** 限制视频应用。到点后自动弹出全屏拦截页，把视频应用切到后台并暂停播放；再次打开会立即再被拦截。

> 不使用无障碍服务，不读取屏幕内容，不联网、不上传数据，无第三方 SDK。

GitHub 仓库：https://github.com/trump547/VideoGuard

直接下载 APK：[GitHub Releases](https://github.com/trump547/VideoGuard/releases/latest)

## 功能

- 所有受控视频 App **共享每日额度**
- **单次连续观看上限**，到点强制休息，休息期间打开立即拦截
- **夜间禁用时段**（默认 01:00–06:00），期间打开受控应用立即拦截，不累计额度
- **全屏拦截页**：成为前台 Activity，视频 App 被切到后台并暂停播放
- **悬浮窗兜底**：拦截页未能弹出时，用全屏悬浮窗盖住视频 App
- 自动识别前台应用（`UsageStatsManager`）
- 预置 18 个主流视频应用包名 + “更多应用…”手动添加任意已安装 App
- 微信视频号**实验性**限制（系统上报的 Activity 类名含 `Finder` 时生效；不读取页面内容）
- **PIN 锁定设置**：加盐 SHA-256 哈希，明文不存手机；可把 PIN 记在电脑上或交给信任的人
- 前台常驻通知：显示服务状态、今日已用/剩余分钟数
- 开机自动启动守护服务（取决于系统“自启动”权限）
- 完全离线：没有 `INTERNET` 权限

## 已测试验证

在 **OPPO PYC110（Android 16 / ColorOS 16）**真机上测试通过：

| 场景 | 结果 |
|---|---|
| 每日额度设为 1 分钟，刷抖音 | 60.4 秒时弹出全屏拦截页，抖音退到后台 |
| 额度用完后再次打开抖音 | 立即再次弹出拦截页 |
| 单次上限 1 分钟 | 约 60 秒触发“休息一下”；休息期间重开抖音立即被拦截 |
| 仅在夜间测试时段内打开抖音 | 立即弹出禁看时段拦截页，已用额度保持 0 |
| 预览拦截页 → 回到桌面 | 正常回桌面，守护服务继续运行 |

截图：[docs/screenshots/main.png](docs/screenshots/main.png)、[docs/screenshots/block.png](docs/screenshots/block.png)

## 重要：ColorOS / OPPO 用户必看

ColorOS 16 对后台应用有严格的省电管控。实测：只加入系统“电池优化白名单”**不够**，打开抖音约 10 秒后守护服务会被系统冻结，计时停在 4 秒左右。必须在应用信息里做以下设置：

1. **应用信息 → 耗电管理 → 完全允许后台行为**（关键；否则守护服务会被冻结）
2. **应用信息 → 权限管理 → 特殊应用权限 → 后台弹出界面 → 允许**（关键；否则到点时拦截页拉不起来）
3. 同样在“特殊应用权限”里允许：**使用情况访问权限**、**悬浮窗**
4. 通知 → 允许
5. 建议：应用信息 → 自启动 / 后台运行 → 允许

本应用首页“必要权限”区有按钮可以跳到对应设置页，也能一键打开“应用信息”。

其他品牌（小米、华为、vivo、荣耀等）请相应允许：自启动、后台运行/后台高耗电、显示在其他应用上层/悬浮窗、后台弹出界面（如有）。

## 使用步骤

1. 安装 APK：从 GitHub Releases 下载 `VideoGuard-1.0.apk`，或自行编译后执行 `adb install -r app/build/outputs/apk/debug/app-debug.apk`（本机 `dist/` 目录不提交到 Git）
2. 打开应用，在“必要权限”区逐项授权：使用情况访问、显示在其他应用上层、通知、电池优化白名单；再按上一节设置 ColorOS 的后台行为和后台弹出界面
3. 授权完成后回到应用，守护服务会自动启动；也可以点“启动”按钮
4. 在“受控应用”里勾选要限制的视频 App，其他 App 可点“更多应用…”添加
5. 在“观看额度设置”里设置每日总额度、单次上限、离开宽限、强制休息、夜间禁用时段，点“保存设置”
6. 默认值：每日 **60 分钟**、单次 **20 分钟**、离开宽限 **30 秒**、强制休息 **5 分钟**、夜间禁用 **01:00–06:00（开启）**
7. 每天 0 点重置每日额度；夜间禁用时段内不累计额度

### 微信视频号（实验性）与建议

非 root 的 Android 无法真正卸载微信内置的视频号模块。本应用的“限制微信视频号”只在系统使用事件上报的微信 Activity 类名包含 `Finder` 时生效，属于实验性功能，可能随微信版本失效；不读取屏幕内容。更可靠的“阉割”方式：

- 微信：我 → 设置 → 通用 → 发现页管理 → 关闭“视频号”
- 微信：我 → 设置 → 青少年模式（不同版本入口略有不同）→ 限制视频号/直播/看一看/搜一搜，并把独立密码交给别人或记在电脑上
- 再把本应用作为兜底

### 防绕过 PIN

- 设置 PIN 后，修改额度、时段、受控应用都必须先输入 PIN；离开页面后自动重新锁定
- PIN 只保存随机盐 + SHA-256 哈希，手机里没有明文；请把明文记在电脑上或交给信任的人
- 当前默认未启用 PIN，可在页面“防绕过 PIN”卡片中自行设置
- 本应用是自控辅助工具：强行停止应用、关闭权限、清除应用数据或卸载都能绕过；请配合 PIN、家人保管和系统自带“健康使用手机”使用

## 技术原理

- **前台识别**：`UsageStatsManager.queryEvents()` 轮询 `ACTIVITY_RESUMED` 事件（约每 500ms），更新当前前台包名与 Activity 类名
- **计时**：前台服务 `GuardService` 用 `SystemClock.elapsedRealtime()` 计算时间差；只有屏幕点亮、未锁屏且前台是受控应用时才累加；每 5 秒持久化到 `SharedPreferences`
- **共享额度**：所有受控包名都从同一个 `usedMs` 扣减每日总额度；单次 `sessionMs` 独立计算
- **离开宽限**：离开受控应用超过宽限时间（默认 30 秒）后单次计时清零；锁屏会暂停
- **拦截**：
  1. 先尝试用 `SYSTEM_ALERT_WINDOW` 权限从后台 `startActivity()` 拉起全屏 `BlockActivity`（ColorOS 还需“后台弹出界面”）。它成为前台 Activity 后，视频 App 被系统切到后台并暂停
  2. 同时添加 `TYPE_APPLICATION_OVERLAY` 全屏悬浮窗兜底；`BlockActivity` 显示后会撤掉悬浮窗
- **每日重置**：按本地自然日（0 点）重置运行数据
- **前台常驻通知**：显示服务状态和今日已用/剩余分钟数
- **开机自启**：`BootReceiver` 收到 `BOOT_COMPLETED` 后启动前台服务（受系统自启动权限影响）

源码结构：

```
app/src/main/java/com/videoguard/app/
  GuardService.kt     核心守护服务（前台服务、UsageStats 轮询、计时、拦截、悬浮窗）
  BlockActivity.kt    全屏拦截页
  BlockContent.kt     拦截页文案与界面工厂
  MainActivity.kt     设置界面（权限、额度、受控应用、PIN）
  Store.kt            配置与运行数据、PIN 哈希
  GuardUtils.kt       权限检测
  BootReceiver.kt     开机自启
```

## 权限说明

| 权限 | 用途 |
|---|---|
| `PACKAGE_USAGE_STATS`（使用情况访问） | 读取应用使用事件，判断当前是否在视频 App 并计时 |
| `SYSTEM_ALERT_WINDOW`（显示在其他应用上层） | 拉起拦截页及悬浮窗兜底 |
| `POST_NOTIFICATIONS` | 前台服务常驻通知 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 后台持续守护 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 引导加入电池优化白名单 |
| `RECEIVE_BOOT_COMPLETED` | 开机后尝试恢复守护服务 |

应用列表通过 Manifest 的 `<queries>`（MAIN/LAUNCHER）获取，不申请全局包查询权限。本应用**不申请网络权限**，无统计、广告或上报 SDK。

## 构建

环境：JDK 17、Android SDK（`platforms;android-35`、`build-tools;35.0.0`、`platform-tools`）、Gradle 8.14.2。

```bash
./gradlew assembleDebug
# Windows: gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- `compileSdk = 35`，`minSdk = 26`（Android 8.0+），`targetSdk = 35`
- 不依赖 AndroidX 或第三方库；界面用原生 View 代码构建，APK 约 1 MB 以内
- 仓库里的 APK 使用 debug 签名，仅适合自用/测试；发布 release 请自行生成 keystore 并配置 `signingConfigs`

## 已知限制

- 不适用于 iOS；iPhone 没有对第三方开放读取其他 App 使用情况并拦截的接口
- 微信视频号识别是实验性的，可能随微信版本失效；不读取屏幕内容
- 前台识别依赖系统使用事件，有约 0.5 秒延迟；计时是近似值
- 悬浮窗兜底时，视频 App 可能仍在后台播放声音；正常配置下全屏拦截页会先工作（已实测通过）
- 清除应用数据、强行停止应用、撤销使用情况访问/显示在其他应用上层权限、卸载应用都会让限制失效；这是非 root 自控工具的固有限制
- 系统重启后的自启受厂商“自启动”权限管控；若服务未恢复，请手动打开一次本应用
- 国产 ROM 版本差异可能使菜单名称与本文不同，请按含义寻找对应开关
- 内置应用包名可能随应用更名/换包而变化；未覆盖的视频 App 可在“更多应用…”中添加

## 许可证

MIT License，见 [LICENSE](LICENSE)。
