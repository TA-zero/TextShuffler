# 文字打乱器 (TextShuffler)
    好像没我醒睡
> 你想说出这种像没睡醒的话吗？来试试文字打乱器吧！

纯 Java、零第三方依赖、零 Gradle 的 Android 工具。支持应用内或全局悬浮窗对输入框文本进行**顺序打乱**或**雾溪文字**转换，且可无损还原。

---

## 功能

| 模式 | 说明 |
|:---|:---|
| 🔀 **顺序打乱** | 打乱文字顺序，标点/空格位置不变。固定种子，相同输入相同输出，可精确还原 |
| 🌫️ **雾溪文字** | UTF-8 字节流强制按 GBK 解码生成乱码。奇数字节自动填充 `0xA1`，保证完全可逆 |

**双向实时同步**：上方输入原文 → 下方实时显示结果；下方粘贴乱码 → 上方自动还原。

---

## 悬浮窗操作

- **短按**：转换当前聚焦输入框文字
- **长按**：切换「打乱」↔「雾溪」模式
- **拖动**：自由移动位置

### 兼容模式

点击兼容模式后，屏幕中央会弹出**迷你主界面**：

- 功能与主页完全一致（输入 → 实时转换）
- 无需返回 App，直接悬浮操作
- 适合不支持无障碍写入的输入框（如微信、MT 管理器等）

---

## 权限

| 权限 | 用途 |
|:---|:---|
| 悬浮窗 | 显示全局胶囊按钮 / 兼容模式窗口 |
| 无障碍 | 跨应用读取/写入输入框文本 |
| `WRITE_SECURE_SETTINGS`（可选） | `adb shell pm grant` 永久授权，打开 App 自动启用无障碍 |

---

## 编译

```bash
# 1. 安装依赖（Termux）
pkg install openjdk-21 aapt2 aapt apksigner d8

# 2. 生成签名（仅首次）
mkdir -p ~/.android
keytool -genkeypair -keystore ~/.android/debug.keystore \
  -storepass android -keypass android -alias androiddebugkey \
  -keyalg RSA -validity 10000 -dname "CN=Android Debug,O=Android,C=US"

# 3. 编译
chmod +x build.sh
bash build.sh

# 产物: build/app.apk
```



---



已知限制


• 无障碍模式不支持微信聊天框、MT 管理器等自定义/自绘控件

• 兼容模式可绕过此限制，直接悬浮窗内转换后手动复制粘贴

• 需目标输入框支持标准无障碍`ACTION_SET_TEXT`（无障碍模式）


---



项目结构


```
src/com/example/shuffler/
├── MainActivity.java              # 主界面、设置弹窗
├── TextShuffler.java              # 可逆打乱算法
├── TextEncoder.java               # 雾溪编解码
├── ShufflerAccessibilityService.java  # 无障碍服务
├── FloatingWindowService.java     # 全局悬浮窗（胶囊按钮）
├── FloatingToast.java             # 自定义浮窗提示
├── EncodingMode.java              # 模式枚举
└── ...                            # 兼容模式相关类
```



---


作者:TAzero|个人学习交流，转载请注明