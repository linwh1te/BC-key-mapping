# Book Cover 原生映射 / Shizuku 客户端

独立 Android 16 (API 36+) Java/AIDL 应用，包名 `com.tinycraft.s8keymap`。主界面用键盘视图编辑按键映射，规则由本地 JSON 驱动；使用 evdev/uinput，不使用 InputManager 注入，不带 ADB 客户端，不需要 root 或解锁 bootloader。Shizuku 由用户另行安装和启动；只接受 shell UID **2000**，拒绝 root / Sui。

## 构建与安装

在仓库根目录，使用现有 Gradle wrapper、JDK 21、Android SDK（平台 `android-37.2`，AGP 9.5.3；运行目标 API 36）：

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21) # macOS；其他系统按实际 JDK 配置
export ANDROID_HOME="$HOME/Library/Android/sdk"
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

先在仓库根目录按 `README.md` / `build.sh` 的要求构建现有 `build/keymap`。该 ARM64 静态 ELF **必须**包含 `S8_KEYMAP_PARENT_PID` 支持；缺失文件、错误架构或缺少支持标记会明确构建失败。Gradle 每次按输入变化生成 APK 资产 `assets/keymap/keymap`，同时从**同一份字节**生成 Java SHA-256 和长度常量。原生文件重建后必须重建 APK；不提交 ELF、生成源码、密钥或 APK。

产物：`android/app/build/outputs/apk/debug/app-debug.apk`。
将 APK 复制到平板，用系统软件包安装器安装。也可由用户自行在电脑运行以下**安装命令**（不是应用运行依赖，本实现没有执行它）：

```sh
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

1. 用户单独安装官方 [Shizuku](https://shizuku.rikka.app/download/)，按其指引以无 root 方式启动。平板目前没有 Shizuku 时，应用显示等待，不会代装或自动启动它。
2. 打开「Book Cover 按键映射」，进入 **设置**，点击 **请求 Shizuku 授权**，在 Shizuku 中允许。拒绝且不再询问时，到 Shizuku 授权管理手动允许。后台、开机与启用按钮均不会弹出 Shizuku 授权请求。
3. 在设置中点击 **启用 / 恢复监听**，可允许通知以查看持续状态。`启用` 是持久化 opt-in，默认关闭，与授权独立。
4. 连接键盘并松开所有键。**等待键盘 ≠ 生效**；仅收到原生 `keyboard grabbed; mapping active` 才显示生效。物理键盘未连接时可长期显示等待。
5. **停用**（界面或通知按钮）清除设置，停止本应用创建的子进程并销毁 UserService，不删除共享锁、不停止未知进程。

## 本地 JSON 配置

唯一生效的配置是应用私有目录中的 `files/keymap.json`（通常为 `/data/user/0/com.tinycraft.s8keymap/files/keymap.json`）。首次打开从 APK 的 `assets/default-keymap.json` 创建；界面编辑和设置中的 **编辑 JSON** 修改的是同一文件。可通过设置导入/导出 JSON；导出的是副本，修改副本后需要重新导入。

```json
{
  "version": 1,
  "rules": [
    { "from": "KEY_ESC", "type": "key", "to": "KEY_CAPSLOCK" },
    { "from": "KEY_TAB", "type": "tap_hold", "tap": "KEY_TAB", "hold": "KEY_LEFTALT" },
    { "from": "KEY_CAPSLOCK", "type": "tap_hold", "tap": "KEY_ESC", "hold": "KEY_LEFTCTRL" }
  ]
}
```

`key` 是一对一映射，`tap_hold` 是单击输出一个键、按住作为修饰键。`from` 不得重复，最多 64 条；`hold` 限 Ctrl、Shift、Alt、Meta 的左右修饰键。已知键使用 Linux `KEY_*` 名称，其他键可用整数代码 1–767 或 `KEY_CODE_数字`。键盘必须实际报告来源键，目标键也须能被 Android 的键盘布局识别；Fn 等特殊键未必可用。当前暂不支持 Karabiner 的任意组合键、层或宏。

文件变更后服务读取并校验完整配置，关闭旧进程并重载；重载时请松开所有按键。格式无效不会覆盖文件或替换当前仍运行的映射，可在设置中修复、导入或恢复默认。单击最长 300 ms；按住 20 ms 或提前组合其他键即激活修饰键，这两个阈值当前不可配置。

## 生命周期与安全边界

- 前台 `specialUse` 服务持有 Shizuku 13.1.5 非 daemon UserService 连接；监听 Binder 到达、死亡和权限结果。开机解锁后的 `BOOT_COMPLETED`、更新、系统粘性重启会按已保存的启用设置恢复监听；Shizuku 返回且仍有授权后重连。无需再次切换开关。
- **Rootless Shizuku 本身在设备重启或 adbd 死亡后需要用户重新启动**。本应用不能保证/代为恢复它，绝不暗中依赖本地、外部或无线 ADB。Shizuku 未运行时只等待。
- UserService 验证自身 UID 和调用者应用 UID；APK `sourceDir` 经 Binder 传入。shell 从已安装 `/data/app/.../base.apk` 读取唯一的指定 ZIP 资产，验证长度、SHA-256。拒绝非规范路径、重复 ZIP 条目。不会读取应用私有目录。
- 验证 shell 所有、非符号链接、0700 的 `/data/local/tmp/s8-keymap-shizuku` 目录；唯一临时文件写入并 fsync，校验成功后 chmod 0700、原子 rename。校验失败不执行。此目录旧摘要版本可留存（不自动删除）；shell/root 等同权限的恶意进程不在隔离边界内。
- 使用 `ProcessBuilder(executable, "--map-config", validatedRules)` **直接执行**原始 ELF，无 shell 包装。规则从本地 JSON 校验后编码；原生层在抓取任何设备前再次验证。环境 `S8_KEYMAP_PARENT_PID=android.os.Process.myPid()`；原生必须验证 `getppid()` 并设置 `PR_SET_PDEATHSIG(SIGTERM)`。UserService 突然死亡也会使 native 释放抓取。客户端 Binder 死亡也触发 UserService 清理；destroy 使用 Shizuku 保留事务号。
- 正常停用对自己持有的 `Process` 发 SIGTERM，等最多 3 秒，再仅对该子进程强制终止。关闭进程会释放 evdev 抓取和 uinput。绝不按名称扫描/杀进程。原生原有 `/data/local/tmp/s8-keymap.lock` 与旧 shell 启动器共享；现有未上锁的文件无需删除。
- 锁占用/锁权限问题显示错误，至少 60 秒后重试；其他退出/连接失败采用 5、10、20…300 秒封顶退避，稳定运行 60 秒重置。绑定超时 35 秒。原生自身的设备重连循环保持不变。无需授权时不反复请求。不会同时主动启动两个子进程；即使跨生命周期短暂竞争，原生共享 flock 仍阻止双重抓取。
- 只解析有限长、固定原生控制消息；不记录输出、不记录输入键，不实现按键日志。前台状态每 2 秒核对 Binder；连接突然死亡时不能宣称仍生效。

## 限制与验证

Samsung 后台/电池策略可能杀死前台服务；可按需为应用允许后台运行。强制停止/Android 的「停止应用」会阻止自动恢复，必须重新打开应用；开机监听也不是 Shizuku 自启动。拒绝通知不会阻止前台服务启动，但普通通知栏可能看不到状态。`specialUse` 面向侧载；商店政策不在此实现范围内。

硬件 evdev/uinput 权限和 SELinux 依赖 ROM；本设备已由用户验证 shell 具备 input/uhid 组并可读取已安装 APK。其他 ROM/次用户/可移动存储安装路径未保证支持（当前只接受 `/data/app`）。无键盘时原生按名字扫描，不会因为找不到设备退出，无法仅靠该协议区分「未插入」和「无法打开 event 节点」；界面因此只声称尚未确认抓取。不能消除停用瞬间按住修饰键、系统输入设备重建等原生层面的边界。

本地测试：`:app:testDebugUnitTest` 覆盖 JSON、规则校验、状态确认和退避；`:app:lintDebug` 可额外检查 Android 静态问题。原生测试覆盖重叠修饰键、重复按键及不同映射；隔离虚拟键盘测试默认、自定义和空映射。

Android 16 模拟器上已验证 Shizuku 授权、JSON 编辑及重启持久化、文件导入导出、配置更改后实际按键输出变化、非法 JSON 不覆盖旧规则，以及 Shizuku 死亡后释放键盘、恢复后自动重连。`test-emulator.py emulator-<端口> --reconnect` 只接受模拟器，会主动重启模拟器内的 Shizuku；**不应对实体平板运行**。`./smoke-native.sh` 是安装后校验原生提取与 shell 执行的开发探针，不证明 Binder 工作状态。目标平板的新版完整 Shizuku/实体键盘流程仍需单独验证。

API 参考：[官方 Shizuku API 文档](https://github.com/RikkaApps/Shizuku-API)、[UserService 官方示例](https://github.com/RikkaApps/Shizuku-API/tree/master/demo)。
