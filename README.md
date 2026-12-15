# Orbit 0.1.0

自用、非官方的 [Antigravity Remote](https://antigravity.google.com/) Android 客户端。Android 10 起，使用手机自带的 Chromium WebView。没有打包浏览器内核，也没有第三方运行时依赖。

**旧版 GeckoView v1.0 已停用，GitHub Release 已撤下。** 新版本保留 dev.uminory.orbit，versionCode 升为 2。用相同密钥可覆盖安装。两个引擎的 Cookie 和缓存不共享，首次打开需要重新登录。覆盖安装不会删除旧引擎的私有数据。若需彻底清理，可清除应用存储再登录，这也会删除本机未同步的信息。

## 使用与边界

- 门户无地址栏，登录辅助页显示主机名。系统状态栏、手势区域、键盘保留安全间距。返回会查找前一个工作区历史条目，根页两秒内连按两次转后台。弹窗和抽屉是否响应后退取决于站点历史。
- 切后台不销毁页面，恢复时不主动刷新。旋转和键盘变化由 Activity 处理。系统仍能暂停脚本或回收进程，流式请求及未发送草稿不保证保留。
- 上传直接进入系统文档选择器，支持网页要求的多选和 MIME 类型，不申请存储或麦克风权限，不录音，不压缩。只在自己主动上传时选择文件。应用按顶层页面判断，无法认证发起选择的子框架。
- 可直接访问的 HTTPS 文件确认后由系统 DownloadManager 保存至 Download/Orbit。系统会接收完整下载链接（可能含临时令牌），不附加 WebView Cookie。需要登录的文件、POST、blob 和 data 下载不支持，外域导航可能转交浏览器。
- 保持系统 WebView 更新。基于默认 UA 移除 wv 和 Version 标记，不固定设备或 Chrome 版本。Google 仍可能拒绝嵌入登录。保留网页原生账号选择与 /u/N/ 路由，不读取 Cookie 内容，不改写 Storage。
- 为登录兼容性允许第三方 Cookie，这也适用于工作区内嵌资源。离开前台会请求刷盘，持久性由站点和 WebView 决定。退出请使用网页登出或清除应用数据。
- Policy.java 列出允许的 HTTPS 顶层主机。外部 HTTPS 用户点击需确认，其他跳转默认拦截。导航过滤不是网络防火墙，无法阻止所有 POST、子框架和页面资源请求。证书错误使用系统默认拒绝策略。无 JS 注入、原生 JS 接口、LAN、OTA、保活服务或网页通知。

## 构建

安装 JDK 21、Android SDK Platform 37.2 和 Build Tools 36.0.0。配置 ANDROID_HOME 或使用 Android Studio 打开工程。Windows 将 ./gradlew 替换为 gradlew.bat。

    ./gradlew :app:assembleRelease

产物为 app/build/outputs/apk/release/app-release-unsigned.apk。用 Android Studio 的 Generate Signed App Bundle or APK 或 Android SDK apksigner 签名。不要将密钥或密码文件提交至仓库。若已装不同签名版本，先保存未同步内容再卸载。

导航和 UA 的独立 JVM 检查（无需 Android SDK）

    javac -d build/checks app/src/main/java/dev/uminory/orbit/Policy.java checks/NavigationCheck.java
    java -cp build/checks dev.uminory.orbit.NavigationCheck

首次真机验收建议使用测试账号，检查首次登录完整跳转、多账号路径、重启会话、附件多选、下载、旋转、键盘和后台切换。构建成功不能证明 Google 服务端兼容性。
