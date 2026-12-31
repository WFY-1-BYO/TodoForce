# TodoForce V2.6 交接与验收记录

> 分支：`release/v2.6`（从 `release/v2.5` 拉出）；版本 `2.6` / versionCode `9`。
> 范围：修复 vivo 安装失败 + 后台高耗电误判 + 省电模式保留动效 + V2.6 iOS Snappy 动效整改（Dock / 新建·导入 / 新建事件规划面板）。

## 一、SDD 决策（实现前锁定）

1. **安装失败根因**：v2.5 APK 只带 v3 签名（`v1=false, v2=false, v3=true`），vivo 安装器/超级守护提示「安装包缺乏开发者证书 / 软件包似乎无效」。V2.6 在 Gradle `signingConfigs.release` 显式启用 `enableV1Signing=true / enableV2Signing=true / enableV3Signing=true`，使用同一 release keystore（证书 SHA-256 `4e4817ef…`）。
2. **后台高耗电状态**：vivo「后台高耗电」无系统 API；v2.5 离开系统页返回即自动置为已开启，属于误判。V2.6 删除自动确认，必须在引导弹窗点击「我已允许」（`guide_confirm_high_power`）才写入偏好。
3. **省电 / 超级省电模式**：按反馈「优美动效是必要的」，`MotionPolicy` 不再因 `isPowerSaveMode` 降级动效；保留应用内「减少动效」开关、低内存、系统动画缩放为 0 三种降级。
4. **V2.6 动效 token 单一来源**：`ui/motion/SnappyMotion.kt` 的 `SnappyTokens` 定义 `press 80ms / dock 340ms ζ0.85 / button 220ms ζ0.85 / sheetIn 500ms ζ0.85 / sheetOut 280ms ζ0.90 / stagger 60ms`；物理量 `stiffness = ω²`、`damping = 2ζω`、`ω = 6.5/T`。
   - Dock：自绘 `DockBar`，`#E4ECE8` 胶囊高 30 / 圆角 15 / 宽 = 项宽−16，`translateX` 走 dock 弹簧；新图标 scale 0.90→1（过冲 ≤1.01）；旧图标同弹簧回 1；颜色 `lerp` 按 clamp 0..1 进度插值；可打断（从当前值续接）。
   - 新建 / 导入：`PillAction` 用 `collectIsPressedAsState` + `rememberPressProgress`；按下 80ms 线性到 0.93，同时「＋ / ↓」rotate 0→90°、scale 1→1.14、叠加 8% 黑（brightness 0.92）；松手 button 220ms 弹簧回位，旋转与缩放共用同一进度/弹簧。
   - 新建事件规划面板：`NewTodoDialog` 改为底部弹出（500ms ζ0.85，translateY = `(1-p) × size.height`），遮罩 alpha 0→0.34 同曲线 clamp；退出 280ms ζ0.90；4 行内容 + 保存按钮按 60ms 错峰上浮 12dp 淡入；点遮罩 / 取消 / 保存均走退出弹簧后再回调。
   - reduced-motion：Dock 立即到位（不缩放/不位移）、按压不做缩放旋转、面板仅保留 1ms opacity。

## 二、改动文件清单

| 文件 | 目的 |
| --- | --- |
| `app/build.gradle.kts` | 版本 2.6 / 9；release 签名显式启用 v1+v2+v3（keystore 从 `-P`/env 读取） |
| `ui/motion/SnappyMotion.kt`（新） | V2.6 iOS Snappy token、按下/图标/Dock 映射与 clamp 唯一来源 |
| `ui/DockBar.kt`（新） | 手机端底部四按钮自绘 Dock 与弹簧胶囊/图标/颜色 |
| `ui/today/TodayScreen.kt` | 新建/导入按钮按压反馈；导入补 ↓ 图标 |
| `ui/newtodo/NewTodoDialog.kt` | 新建事件规划面板改为底部弹簧进出 + 内容错峰 |
| `ui/motion/MotionSpec.kt` | 移除省电模式降级原因（保留 app 开关/低内存/动画缩放 0） |
| `ui/settings/SettingsScreen.kt` | 高耗电引导新增「我已允许」显式确认；文案同步；高耗电返回后不再自动判定 |
| `ui/settings/SettingsViewModel.kt` | 高耗电未确认文案改为「尚未确认…点我已允许」 |
| `ui/AppRoot.kt` | 删除 `awaitingHighPowerReturn` 自动确认；底部导航改用 `DockBar` |
| 测试（新/改） | `SnappyMotionTest`、`DockBarTest`、`NewTodoDialogTest`；`TodayScreenTest` / `SettingsScreenTest` 新增用例；`MotionSpecTest` / `MotionPolicyTest` 按 V2.6 需求更新省电断言 |

## 三、验收对照（第 6 节逐条）

| 验收项 | 状态 | 说明 |
| --- | --- | --- |
| Dock 点按 → 胶囊停稳 = 340ms（±30ms），全程无匀速段 | 单测已覆盖（参数/物理量/模拟时钟） | `SnappyMotionTest` 校验停稳时长 ±30ms；`DockBarTest` 模拟时钟验证位移与三连击续接；真机慢放 0.25× 需真机验证 |
| Dock 新图标 scale 0.90→1，过冲 ≤1.0% | 单测已覆盖 | `dockIconScale` 0.90→1，峰值约 1.0006（≤1.01）；真机视觉需验证 |
| Dock 图标文字颜色同步渐变、无跳色、不越界 | 单测已覆盖（clamp 与进度同源） | 颜色由同一 progress 经 `colorProgress` clamp 后 `lerp`；真机看色需验证 |
| 新建/导入按下 80ms 内到 0.93；松手 220ms 回 1 | 单测已覆盖（token/物理量/进度映射） | 旋转/缩放/压暗共用同一 progress；真机手感与慢放需验证 |
| 「＋」旋转 0→90°→0 与按钮缩放共用同一弹簧/时长 | 单测已覆盖（同一 progress + buttonSpring） | 代码结构保证，真机需验证 |
| 面板进入 500ms、退出 280ms，退出 < 进入 | 单测已覆盖 | `SnappyMotionTest` 校验两档时长；`NewTodoDialogTest` 验证取消等待退出弹簧；真机需验证 |
| 面板 4 行内容错峰落定，到位时 opacity ≥ 0.95 | 单测已覆盖（错峰 60ms / 可见阈值） | `NewTodoDialogTest` 验证 0..4 块均出现；真机需验证落定瞬间观感 |
| 连续快速点击 3 次：从当前值续接、无突跳 | 单测已覆盖（Dock 位置三连击 + 缩放续接逻辑） | `DockBarTest` 三连击位置单调续接；真机需验证 |
| prefers-reduced-motion 全部降到 1ms，仅保留 opacity | 单测已覆盖 | Dock 立即到位、按钮无缩放旋转、面板 1ms opacity；`NewTodoDialogTest` 验证 reduced 无延迟 |
| vivo 安装器可安装（v1/v2/v3 签名） | 单测/工具已验证 | `apksigner verify --min-sdk-version 21 --max-sdk-version 34`：v1/v2/v3 均 true；真机安装需验证 |
| 后台高耗电不点「我已允许」不显示已开启 | 单测已覆盖 | `SettingsScreenTest` 验证显式按钮回调；`AppRoot` 已移除自动确认；真机需验证 |
| 省电/超级省电模式仍保留完整动效 | 单测已覆盖 | `MotionSpecTest` / `MotionPolicyTest` 断言 powerSave 不降级；真机需验证 |

## 四、未解决问题与风险

- 本环境无 adb / 模拟器 / 真机：所有时长、黑帧、叠影、颜色、手感与 vivo 安装/系统页行为均**需真机验证**，未标记真机通过。
- 新签名与 v2.4 不兼容（与 v2.5 相同证书但 v2.5 安装器失败）：安装 v2.6 前请先卸载旧版。
- 高耗电为 vivo 私有开关，无系统 API；「我已允许」仍属用户自述确认，App 无法自动校验系统开关是否真的打开。
- 面板退出经自定义 Dialog 内的弹簧动画，返回键（AppRoot BackHandler）仍立即关闭（不走退出动画）；如需统一可后续处理。
- 签名 keystore 不提交仓库：构建需传 `-Ptodoforce.keystore=... -Ptodoforce.storePassword=... -Ptodoforce.keyAlias=... -Ptodoforce.keyPassword=...`（或对应环境变量）。
