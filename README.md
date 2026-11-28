# F50 控制台

面向中兴 F50（MU300）的 Android 内网管理应用。支持 OpenWrt LuCI、OpenClash、Mihomo 面板、OpenList、原厂后台和故障记录。运行要求 Android 10 或以上。

## 1.0.2

- Zashboard 和 MetaCubeXD 默认在应用内打开，卡片菜单保留浏览器入口。

## 1.0.1

- 修复 Zashboard 和 MetaCubeXD 在 Android WebView 中数据区空白的问题。
- 让内嵌网页延伸到透明手势区，并为 Zashboard 浮动导航保留点按空间。
- 修复 OpenList 管理页抽屉、标题遮挡和「关于」页面，保留 SSH 密钥表的横向滚动。

## 使用

连接 F50 的 Wi-Fi，再从首页选一个管理后台。Zashboard 和 MetaCubeXD 默认内嵌，卡片菜单和内嵌页菜单均可切到 Chrome。两个面板首次连接时，请在其连接页面填写所需的 Mihomo 控制器密钥。OpenList 的「关于」页需要联网读取项目的公开 README。

如需记住登录，在对应页面通过「网页选项」中的「保存当前登录表单」设置。凭据由 Android Keystore 保护，自动填写限定于已绑定的 Wi-Fi 和已识别的表单。

源码中的 `192.168.77.1` 和 `192.168.0.1` 是应用使用的 F50 局域网默认地址。发布包的应用 ID 为 `dev.f50.console`。

## 构建

安装 JDK 21、Gradle 8.14.3 和 Android SDK Platform 36，配置 `ANDROID_HOME`。

```shell
gradle testStableDebugUnitTest assembleStableRelease
```

生成的未签名 APK 位于 `app/build/outputs/apk/stable/release/`。自行构建时使用自己的签名密钥。
