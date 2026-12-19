# Orbit 0.5.0

自用、非官方的 [Antigravity Remote](https://antigravity.google.com/) Android 客户端。Android 10 起，使用手机自带的 Chromium WebView。没有打包浏览器内核。标准版使用 AndroidX WebKit 1.18.0 及其传递依赖。可选基础版只使用系统 API。

**旧版 GeckoView v1.0 已停用，GitHub Release 已撤下。** 新版本保留 dev.uminory.orbit，versionCode 升为 14。用相同密钥可覆盖安装。两个引擎的 Cookie 和缓存不共享，首次打开需要重新登录。覆盖安装不会删除旧引擎的私有数据。若需彻底清理，可清除应用存储再登录，这也会删除本机未同步的信息。

## 0.5.0 常用控件汉化

标准版默认开启简体中文。**双指长按网页约 0.6 秒 → 常用控件简体中文**，可随时切回原文，无需刷新。开关状态保存在本机。基础版和不支持隔离脚本的 WebView 保持网页原文。

- 本地词典包含 254 条常用文案，覆盖新建与搜索对话、输入提示、语音、菜单、模型选择、文件下载、复制、设置和常见状态。按完整短语匹配，不翻译模型名称、长段文字或任意英文。没有对应词条或无法识别的控件保留原文。
- 标准版在现有阅读隔离环境中处理按钮、菜单项、标签页、提示和输入框占位符等。只更新匹配的文字节点和显示属性，不替换整个控件，不修改输入值。按帧批量处理新控件和变化的标签，切回原文时保留页面在此期间更新的内容。
- 跳过已识别的消息正文、代码、终端、可编辑文字、文件名和登录页。保护依赖网页标记，若网站把自定义名称显示为普通控件且恰好与词典完全相同，仍可能误译。可用开关核对原文。
- 词典选自 [ypwhs/antigravity-zh-cn](https://github.com/ypwhs/antigravity-zh-cn) 和 [MilkorCoke/antigravity-web-zh-cn](https://github.com/MilkorCoke/antigravity-web-zh-cn)，另补充短语。未引入第三方脚本运行时、词条采集、联网翻译或自动更新。见 [词典](app/src/preview/assets/i18n/zh-CN.json)、[控件处理脚本](app/src/preview/assets/i18n/controls.js) 和 [MIT 许可及署名](app/src/preview/assets/i18n/NOTICE.txt)。三份文件随标准版 APK 分发。
- 桌面测试命令为 `python3 checks/reading-check.py`。模拟页面覆盖顶层、跨域工作区框架、动态菜单、原文恢复、事件保留、登录跳转和排除区域。词条数量是内置词典规模，实际命中取决于网站版本和页面结构。

## 0.4.0 长对话和代码阅读

**两指同时按住页面约 0.6 秒**即可打开 Orbit 工具。常用单手操作时，打开「单手工具按钮」，把图标拖到屏幕任一侧。按钮只出现在应用内，默认关闭，记住停靠侧和相对高度。

| 操作 | 使用方式 |
| --- | --- |
| 页内查找 | 点「页内查找」或按 Ctrl+F，输入关键词，用上下箭头切换。Ctrl+G 或 F3 找下一处，加 Shift 反向。Esc 或 × 关闭。系统返回先收起键盘，再关闭查找。 |
| 长对话跳转 | 轻点要阅读的对话区，再打开工具选「到顶部」或「到底部」。标准版成功跳转后约 5 秒内可点「回到原位」。 |
| 代码块自动换行 | 默认关闭。在工具中开启后，长代码行按容器宽度折行。关闭即移除样式。仅改变显示，不重写代码文本。 |

查找交给 WebView 的 findAllAsync 和 findNext。关闭、离开工作区或 Activity 停止时清空查找栏，应用不保存或上传查找词。站点尚未加载的消息和虚拟列表中已卸载的部分可能搜不到。跳转根据页面中央可见的滚动容器定位，历史消息加载或页面重新布局可能使恢复位置有偏差。

标准版在独立于下载通道的 WebKit 脚本环境运行 Reading.java。来源限 HTTPS 的 antigravity.google.com 及工作区内的 antigravity.static.usercontent.goog 框架。脚本用可信按下事件标记当前框架，向应用传递固定状态词。跳转时在页面内短暂保留滚动位置，换行只对普通 pre 和其中的 code 生效，排除常见编辑器、可编辑区域和 grid。阅读脚本不向原生层传送网页文字，不读取表单值、剪贴板或 Cookie，不改写网络函数。基础版和不支持隔离脚本的 WebView 使用系统整页滚动，不提供换行开关和跳转撤销。

本地可用 Python Playwright 和 Chromium 运行 `python3 checks/reading-check.py`，在模拟页面验证普通与倒序列表、撤销、动态代码、登录页和跨域限制。真机请同时验证输入法、横竖屏切换、单手按钮拖动、文件下载和网页语音。

## 0.3.0 原生下载体验

- 标准版默认包含隔离下载。点击网页生成的 Blob 或 data 文件时，可以修改名称，选择「保存」写入 Download/Orbit，或选「另存为…」通过系统文档选择器指定位置。系统可能列出云端提供商，请留意所选位置。普通 HTTPS 下载仍交给 DownloadManager。
- 已匹配的 Blob 会显示原始大小，保存时显示进度，可取消。请保持页面打开。默认位置失败时尝试删除 MediaStore 未完成记录。另存为时 Orbit 不删除文档提供商返回的 URI，失败或取消后可能留下部分文件。完成后可点「打开」或「分享」，只向选中的应用授予该文件的临时读取权限。
- 支持 WEB_MESSAGE_ARRAY_BUFFER 的系统 WebView 在隔离通道优先传输 192 KiB 二进制分块，校验发送框架、请求序号和分块长度。缺少支持或脚本发送抛错时使用 Base64。只在用户确认后传输正文，Blob 上限仍为 128 MiB。
- 在 Antigravity 顶层页面和其不透明子框架的独立脚本世界监听下载链接和 Navigation API 的 downloadRequest，不替换页面函数。在桌面 Chromium 测试中，顶层未挂入 DOM 的下载链接可取名，不透明沙箱未触发该导航事件。若无文件名和有效 MIME，另可根据文件头建议 PDF、PNG、JPEG 和 ZIP 后缀。ZIP 容器也可能是其他格式，保存前请核对。
- 桌面模拟测试覆盖二进制传输、发送异常回退、取消后停止读取、顶层链接立即撤销、沙箱预览和文件名。Android 文件提供商、打开与分享、实际站点的文件名仍需在设备上验证。

## 0.2.5 下载命名

- 下载 blob 和 data 文件时可以在确认框修改完整文件名。保存时按最终扩展名选择 MediaStore 类型，不转换文件内容。文件名中的路径分隔符和控制字符会被替换。系统可能对重名文件自动编号。
- 标准版在匹配的预览下载链接上保留 download 属性，优先采用它提供的文件名，其次读取 WebView 的 Content-Disposition。网页通过未挂载的链接触发下载时可能取不到原名，此时使用 Orbit 加时间戳。
- 无可用扩展名时参考 Blob 类型和系统 MIME 映射。对类型缺失、通用二进制或纯文本的小文件（最多 64 KiB），隔离脚本可在本地检查完整 UTF-8 文本并建议 .md（含井号标题）或 .txt。此建议可能出错，保存前可修改。确认前传回名称、类型和建议后缀，不传文件正文。无法识别时保留 .bin。
- 测试命令见下方。另可单独编译 FileNames.java 和 checks/FileNamesCheck.java，运行 dev.uminory.orbit.FileNamesCheck。

## 0.2.4 不透明来源下载实验

0.2.x 通过 -PpreviewDownloads 启用此功能，从 0.3.0 开始标准版默认启用。

- 需要系统 WebView 支持 JS_INJECTION_IN_FRAME_AND_WORLD 和 WEB_MESSAGE_LISTENER。若提示不支持，更新系统 WebView 后重试。没有向页面世界注入接口的兼容模式。
- 标准版在所有框架的独立脚本世界注册消息端口和启动脚本。不透明子框架须有 Antigravity 顶层页面。Android 只在工作区接受消息。
- 0.2.4 支持外层工具栏触发内层下载。最近 5 秒内须有工作区触摸或框内可信操作。应用优先匹配框架报告的完整 blob:null/ 链接，其次选直接交互的框架，最后才尝试唯一登记的框架。最多登记 32 个框架，不广播文件链接。WebView 不提供下载发起框架，此匹配可能失败。
- 框架尝试在本地读取临时文件。对挂在文档内的下载链接，点击时可提前保留对象最多 5 秒以应对立即撤销。仅收到匹配的下载请求且用户确认后才向应用分块传送并保存到 Download/Orbit，限制 128 MiB。没有修改网页的 fetch、URL.createObjectURL 或 click 方法。
- 若提示没有已连接框架，说明未收到有效的隔离框架注册。若提示多个框架未匹配，可尝试关闭其他预览后再次下载。若文件在其他框架或 Worker 中生成、链接提前撤销、脚本受限或框架已关闭，仍可能无法读取。请保留提示文字，无需提供临时链接。
- 桌面回归测试需要 Python Playwright 和 Chromium，在仓库根目录运行 python3 checks/preview-check.py。测试模拟消息端口，验证沙箱内的普通读取、外层工具栏触发、点击后立即撤销、二进制内容和释放。Android 回调和实际站点仍需真机验证。

## 0.2.2 临时文件诊断与文本保存

遇到下载失败时，提示会区分 blob:null/、跨来源链接、地址格式和同源读取失败。只显示固定分类，不记录文件标识、查询参数或正文。blob:null/ 说明地址使用不透明来源，单凭地址无法确定创建链接的具体框架。

请优先尝试从对话卡片或文件列表下载原件。若只有可复制文本，复制后双指长按工作区，选择「粘贴保存文本」，手动粘贴并选择 .md 或 .txt。按 UTF-8 保存到公共 Download/Orbit，最多 100 万个 UTF-16 代码单元。应用不自动读取剪贴板。保存的是粘贴的文字，不能还原原始 Markdown 格式、PDF、图片或其他二进制附件。

## 0.2.1 网页文件下载

- 工作区生成的同源 blob 文件（最多 128 MiB）和 data 链接（最多 8 Mi 个字符）可确认后保存到 Download/Orbit。保存期间保持页面打开。网页未提供原始文件名时，根据 MIME 类型推断文件名。
- 仅处理 blob 时使用临时 evaluateJavascript，读取当前页面的同源对象并分块传回。没有常驻 Hook、Cookie 导出或原生 JS 接口。跨来源 iframe 的 blob、已撤销链接以及被站点 CSP 阻止的读取可能失败。data 由本地代码解码。仅确认后通过 MediaStore 写入，失败时尝试清理未完成文件。
- 本地验证可运行 node checks/blob-check.mjs，并用 javac 编译 Policy.java、LocalFile.java 和 checks/LocalFileCheck.java 后运行 dev.uminory.orbit.LocalFileCheck。

## 0.2.0 工作区工具

两指同时按住网页约 0.6 秒，打开底部面板。滚动、捏合或提前松开会取消手势。单手操作时，在工作区没有可返回的历史记录且键盘已收起时，按一次系统返回，再点底部提示。外接键盘可用 Ctrl + 逗号。

- **阅读字号** 每次调整 10%，范围 70% 至 160%。点中间百分比恢复 100%。偏好保存在应用内，登录页使用 100%。网页自己设置的固定尺寸区域可能不会跟随变化。
- **保持亮屏** 默认关闭。本次阅读开启后，在 Activity 停止或进入登录页面时自动关闭。不会申请唤醒锁或保持后台连接。
- **防止截屏与录屏** 默认关闭。开启后持久化偏好，使用 Android FLAG_SECURE 保护主窗口。截图、录屏和投屏可能显示黑屏，具体取决于系统。系统文件选择器、外部浏览器和下载文件不受此设置保护。
- **刷新与首页** 需要确认。下载按钮打开系统下载列表。下载确认框会显示来源、文件名和已知大小。系统不认识网页要求的某种文件扩展名时，文件选择器显示全部文件，网站仍可拒绝不支持的类型。
- **连接恢复** 首屏加载持续约 12 秒时提供手动重试。主文档网络错误、408、429 和部分服务器错误显示恢复页。仅工作区 GET 请求可重试原网址，登录及 POST 请求回首页重新开始。不会自动重发消息，不能恢复已经中断的流式输出或被系统回收的草稿。

## 网页麦克风

点网页输入框的麦克风，确认 Orbit 展示的来源后，按系统提示允许录音。首次未授权时才向 Android 请求 RECORD_AUDIO。文件上传、启动、登录不会触发应用自己的录音流程。

- 每当 WebView 发出新的采集请求，Orbit 都要求用户确认。回调不提供手势标记。同一个网页可能复用已打开的音轨或已有授权，确认不代表限时授权。用网页按钮停止，检查系统麦克风指示灯；需要撤销时在系统设置中关闭 Orbit 的麦克风权限。
- 顶层必须是 HTTPS antigravity.google.com 工作区。仅接受工作区同源请求或来自 https://antigravity.static.usercontent.goog 的语音请求。确认框显示实际请求主机。后者也支持工作区内的阅读辅助，不能作为应用内顶层页面。即使同时申请视频也只授予音频。登录域和其他子域不继承权限。若出现“已拦截媒体请求”，请记录提示中的主机名，无需发送账号、网址参数或 Cookie。
- 网页负责处理及传输音频，Orbit 不保存录音。0.1.3 增加 MODIFY_AUDIO_SETTINGS 普通权限，允许 WebView 在创建录音流时选择通信设备，无额外系统弹窗。此权限允许更改系统音频设置，Orbit 自身不主动切换扬声器或设置音量，未申请摄像头或蓝牙权限。播放仍要求用户手势。实时通话路由、自动播报和 Web Speech API 支持取决于 Android、WebView 及网站。
- 真机检查建议覆盖首次允许、系统拒绝、取消、切后台、重试和停止后麦克风指示灯。若完全没有来源确认，请检查系统 WebView 版本、系统麦克风开关及页面是否实际发起采集请求。

## 使用与边界

- 门户无地址栏，登录辅助页显示主机名。系统状态栏、手势区域、键盘保留安全间距。返回会查找前一个工作区历史条目，根页两秒内连按两次转后台。弹窗和抽屉是否响应后退取决于站点历史。
- 切后台不销毁页面，恢复时不主动刷新。旋转和键盘变化由 Activity 处理。系统仍能暂停脚本或回收进程，流式请求及未发送草稿不保证保留。
- 上传直接进入系统文档选择器，支持网页要求的多选和 MIME 类型，选文件时不申请存储或麦克风权限，不录音，不压缩。只在自己主动上传时选择文件。应用按顶层页面判断，无法认证发起选择的子框架。
- 可直接访问的 HTTPS 文件确认后由系统 DownloadManager 保存至 Download/Orbit。系统会接收完整下载链接（可能含临时令牌），不附加 WebView Cookie。需要附加 Cookie 的下载以及 POST 下载仍不支持，外域导航可能转交浏览器。
- 保持系统 WebView 更新。基于默认 UA 移除 wv 和 Version 标记，不固定设备或 Chrome 版本。Google 仍可能拒绝嵌入登录。保留网页原生账号选择与 /u/N/ 路由，不读取 Cookie 内容，不改写 Storage。
- 为登录兼容性允许第三方 Cookie，这也适用于工作区内嵌资源。离开前台会请求刷盘，持久性由站点和 WebView 决定。退出请使用网页登出或清除应用数据。
- Policy.java 列出允许的 HTTPS 顶层主机。外部 HTTPS 用户点击需确认，其他跳转默认拦截。导航过滤不是网络防火墙，无法阻止所有 POST、子框架和页面资源请求。证书错误使用系统默认拒绝策略。基础版无常驻脚本。两个版本均无网页可见的原生 JS 接口、LAN、OTA、保活服务或网页通知。

## 构建

安装 JDK 21、Android SDK Platform 36 和 Build Tools 36.0.0。配置 ANDROID_HOME 或使用 Android Studio 打开工程。Windows 将 ./gradlew 替换为 gradlew.bat。

    ./gradlew :app:assembleRelease

如需无 AndroidX 的基础版，请使用 ./gradlew -PbasicDownloads :app:assembleRelease。基础版不支持 blob:null/。两个版本共用包名、版本号与输出路径。

产物为 app/build/outputs/apk/release/app-release-unsigned.apk。用 Android Studio 的 Generate Signed App Bundle or APK 或 Android SDK apksigner 签名。不要将密钥或密码文件提交至仓库。若已装不同签名版本，先保存未同步内容再卸载。

导航和 UA 的独立 JVM 检查（无需 Android SDK）

    javac -d build/checks app/src/main/java/dev/uminory/orbit/Policy.java checks/NavigationCheck.java
    java -cp build/checks dev.uminory.orbit.NavigationCheck

首次真机验收建议使用测试账号，检查首次登录完整跳转、多账号路径、重启会话、附件多选、下载、旋转、键盘和后台切换。构建成功不能证明 Google 服务端兼容性。

## 0.1.0 同版本修订（versionCode 2）

- 登录地区域名来自 [Google 支持的域名清单](https://www.google.com/supported_domains) 的 187 项静态快照。只匹配 accounts 加完整清单域名，不允许任意后缀、额外子域或非标准端口。清单表示 Google 域名范围，不能证明每个主机都实际用于登录。客户端运行时不下载列表。更新时可将官方纯文本保存到本地，把路径作为 NavigationCheck 的第一个参数做全表检查。
- 保留 Chromium 的 LOAD_DEFAULT 与私有 HTTP 缓存。检查匿名首页时，文档返回 no-store，一份带版本标识的 gstatic 脚本返回 public, immutable, max-age=31536000 并按 Origin 和 Accept-Encoding 区分。具体以每次响应为准。未打包 HTML、注入预加载、接管请求或绕开服务器缓存策略。重新验证、资源 URL 变化、系统回收缓存都可能导致重新下载。
- 在窗口安装前发起首页请求，本地启动图标在页面提交可见、加载结束或出错时隐藏，无固定等待。首次加载和同一前端版本下的二次冷启动应分别实测。用强制停止后重新打开模拟冷启动，不要清除数据或缓存。启动图标消失不等于 SPA 已可交互。
