# Orbit

个人使用的非官方 Google Antigravity Remote 客户端。仅面向 Android 10 及以上 arm64-v8a 设备。无须电脑桥接。源码入口位于 app/src/main/java/dev/uminory/orbit。

## 构建和签名

使用 JDK 21、Android SDK Platform 37.2、Build Tools 36.0.0。设置 ANDROID_HOME 或使用 Android Studio 打开工程。首次构建需要联网下载 Gradle 和 Mozilla GeckoView 等依赖。Windows 请将 ./gradlew 换成 gradlew.bat。

    ./gradlew :app:assembleRelease

输出 app/build/outputs/apk/release/app-release-unsigned.apk。推荐使用 Android Studio 的 Generate Signed App Bundle or APK → APK → release 创建个人签名包。妥善离线保存密钥，后续覆盖安装使用同一密钥。不要将签名材料放入版本库。assembleDebug 仅用于测试。不要在调试包中登录主力账号。

## 操作

- 打开后直达门户。保留系统状态和导航区域，无浏览器工具栏。Google 登录期间展示主机名。登录后清理返回历史，站内优先网页后退，根页面两秒内连按两次转入后台。抽屉是否响应后退取决于网页历史。
- 点击网页附件按钮，可选择系统文件或图片，网页允许时支持多选。单批最多 16 个，合计不超过 256 MiB。选择器显示全部文件，仍需遵守网站允许的格式。
- 选择录制音频并授予麦克风权限。五分钟内点“作为附件”将原始语音编码为 AAC/M4A 交给页面。切后台、超时或取消会放弃录音。没有语音转文字或独立模型 API。网页必须先触发文件输入并支持音频。选择后页面即可读取，不能假设必须点击发送才上传。
- HTTPS 附件响应会打开系统另存为。下载利用已有响应流，不导出 Cookie。暂不支持分段续传、网页 blob 自定义下载及后台下载保障。中断后请删除不完整文件。
- 非隐私 Gecko 会话使用应用私有配置文件。切换应用和旋转时尽量保持同一页面。进程被系统杀死后从主页重启，持久 Cookie 受站点策略控制。退出可使用网站登出；彻底重置请在 Android 设置中清除 Orbit 全部数据。

## 安全边界

MainActivity 仅允许两个 HTTPS 顶层主机 antigravity.google.com、accounts.google.com，外部 HTTPS 用户点击需确认。这里没有限制所有子资源或 iframe。文件请求按顶层站点判断，不验证具体子帧。只在自己主动点击上传时选文件。登录跳转到额外域、要求独立弹窗或 Google 拒绝嵌入环境时可能无法登录，请使用官方浏览器。未伪装 UA、读取登录 Cookie、注入 JS、实现 OTA 或常驻服务。

Transfers 仅为用户主动录音申请麦克风。临时附件放在应用私有缓存，下一次创建 Activity 时清除超过一天的附件目录，系统也可能提前回收。网页通知、页面直接使用麦克风或摄像头、目录上传均未启用。GeckoView 有自己的网络与存储行为，顶层导航限制不代表所有通信均在两个域名内。定期核对 Mozilla 安全更新并手动升级 GeckoView 依赖。

## 真机验收建议

使用测试账号验证登录、账号切换、重启持久化、IME 遮挡、旋转和返回手势。测试单选、多选、拒绝录音权限、切后台取消、短音频发送及回放、下载内容一致性和外链确认。确认服务端确实接受音频后再依赖此功能。

## 依赖核验

- Gradle 9.4.1 Wrapper JAR SHA-256 为 55243ef57851f12b070ad14f7f5bb8302daceeebc5bce5ece5fa6edb23e1145c。发行包校验值在 gradle-wrapper.properties。
- GeckoView 162.0.20261214154921 AAR SHA-256 为 e44d0062d8b3e36effc1d1a1e7069ec7eeed390861973211edbc3dd871dbf7dc，与 Mozilla Maven 模块元数据一致。
- GeckoView 的 Manifest 还声明网络状态、唤醒锁和音频设置权限。Orbit 没有后台保活任务。可用 Android Studio APK Analyzer 核对合并清单。
