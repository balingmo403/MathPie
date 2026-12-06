# 数学派

面向数学试卷拍照识题的 Android 原生工程，帮助家长与学生识别题目、核对条件并查看多种解题思路。

初衷：为解决家长给孩子辅导数学作业的痛点，遂有了这个开源的 app 项目。
欢迎参与开发完善，联系邮箱：balingmo403@163.com。

**文档最后更新：2026-12-06。本文是项目现状、更新历史和后续开发的统一入口。**
后续开发前先阅读“当前功能”“更新记录”“已知限制与待办”。
所有新增功能、行为修改、bug 修复，都必须在交付前同步记录到本文，具体见“文档维护约定”。

## 项目信息与环境

| 项目 | 当前值 |
| --- | --- |
| 应用显示名称 / Gradle 工程名称 | 数学派 |
| 当前工作目录 | 数学帮（显示名称修改没有重命名目录） |
| applicationId / namespace | com.mathhelp.app |
| versionName / versionCode | 0.1.0 / 1 |
| minSdk / compileSdk / targetSdk | 26 / 35 / 35 |
| JDK / Gradle Wrapper / AGP | 17 / 8.9 / 8.7.3 |
| Kotlin / Compose BOM | 2.0.21 / 2024.10.01 |
| CameraX / ONNX Runtime Android | 1.4.0 / 1.19.2 |

版本以 [app/build.gradle.kts](app/build.gradle.kts)、
[依赖目录](gradle/libs.versions.toml) 和 Gradle Wrapper 配置为准。
应用版本号尚未随每次功能修改递增，下方更新记录不等同于正式发行版本。

## 当前功能

| 功能 | 已实现行为 | 网络需求 / 范围 |
| --- | --- | --- |
| 拍照 | CameraX 取景、拍摄、照片预览；拍照按钮水平居中 | 本地；需要相机权限 |
| 本地选图 | 首页“从本地选择图片”，使用系统图片选择器 | 不额外申请存储权限；图片读取由系统提供 |
| 图片裁剪 | 拍照或选图后进入裁剪页；拖动四角调范围、框内拖动位置，保存裁剪结果 | 本地矩形裁剪，无透视校正 |
| 文字试题 | ML Kit 中文与数字 OCR，显示错误并支持人工修改 | 本地 |
| 数学公式 | RapidLaTeXOCR ONNX 输出 LaTeX，再人工校正 | 本地；适合紧密裁剪的清晰印刷公式 |
| 图像预处理 | 受控采样、EXIF 方向校正、透明背景合成、灰度/对比度；公式去白边、缩放、填充、归一化 | 本地；几何图片保留彩色标记 |
| 几何识别 | 小学/初中/高中选择，提取题干、明确图形条件、求解目标和待核实项 | 独立在线视觉 API；断网不能自动识别几何图形 |
| 几何条件核对 | 对照原图编辑并勾选核对后解题；往返设置/结果页保留当前图片对应的编辑状态 | 人工核对，不等于形式化证明 |
| DeepSeek 解题 | 提交题目或核对后的几何条件，要求完整 JSON、多种有意义的解法及检查说明 | 在线；需配置解题模型 |
| 结果展示 | 最终答案、多解法标题/步骤卡片、检查说明、模型置信标记；解析失败显示错误和原文 | 已实现，不再属于待办 |
| 模型配置 | DeepSeek 和在线视觉模型分别配置 Base URL、模型名、API Key | 应用内保存后生效，可用不同服务商 |
| 异常处理 | 配置校验；几何识别的断网、DNS、连接、超时、证书、授权、限额与接口错误提示；支持取消 | 几何失败不自动降级为本地文字 OCR |

首页入口为拍照、本地选图、模型配置；识别确认页提供“文字试题”“公式”“几何题”。

## 使用流程

### 文字试题与公式

拍照/选图 → 裁剪 → 选择“文字试题”或“公式” → 本地识别 → 人工校正文字/LaTeX
→ 提交 DeepSeek → 查看答案、多解法与检查说明。

公式模式一次识别一个清晰公式，不负责整页布局与多题分割。

### 小学、初中、高中几何题

1. 拍照/选图，裁剪时保留一道题的完整文字和图形。
2. 选择“几何题”，进入几何识别页并选择学段。
3. 在“模型配置”填写在线视觉模型。
4. 点击“在线识别几何题”，图片发送到用户配置的视觉服务。
5. 对照原图核对点名、长度、角度、平行/垂直等明确标记，修改识别文本。
6. 勾选已核对，将文字条件提交 DeepSeek 解题。

这是两次独立调用：视觉 API 接收图片；DeepSeek 接收核对后的文字条件。
不能仅凭图形外观认定垂直、等长或平行，不确定项保留为待核实。
三个学段对应不同的解题提示，不代表所有年级、题型的准确率已经验收。

## 模型配置

### 推荐：应用内设置

打开首页设置或几何页“模型配置”，分别填写：

| 配置区域 | 字段 | 用途 |
| --- | --- | --- |
| DeepSeek 解题模型 | Base URL、模型名称、API Key | 数学推理、答案与多解法 JSON |
| 在线视觉识别模型（几何题） | 视觉 Base URL、视觉模型名称、视觉 API Key | 题干与图形条件联合识别 |

应用内保存值优先于编译时默认值，配置分别存储在 SharedPreferences 中。
保存后直接生效，无需重新安装。修改 properties 后需重新编译；手机已有保存值时，
重新编译不会覆盖它，应在应用设置中修改。

视觉服务需支持 OpenAI 兼容 Chat Completions 的 image_url 消息，
模型名称填写服务商实际提供的视觉模型 ID。
Base URL 填兼容 API 根路径，**不含 /chat/completions**。
仅支持该兼容协议，不能直接填只有原生私有协议的地址。
使用在线 API 无需自己部署；默认视觉地址和模型留空，不自动访问某个云服务。
视觉 Key 与 DeepSeek Key 独立，不自动复用。

### 可选：编译时默认值

复制 [deepseek.properties.example](deepseek.properties.example) 为根目录 deepseek.properties：

```properties
baseUrl=https://api.deepseek.com/
model=deepseek-chat
apiKey=填写你自己的解题模型密钥
```

复制 [geometry.properties.example](geometry.properties.example) 为根目录 geometry.properties：

```properties
# 填写服务商提供的兼容 API 根路径和支持 image_url 的模型 ID
baseUrl=
model=
apiKey=
```

两个真实配置文件均已被 .gitignore 排除。禁止在文档、示例、日志或提交中写真实 Key。
properties 默认值会进入 APK 的 BuildConfig，不能当作保密方案；
正式分发应避免打包真实默认 Key，按产品需要使用用户自填 Key 或后端代理。

Release 版视觉接口要求 HTTPS；Debug 版额外允许 HTTP，供本机/局域网调试。
自建 Qwen3-VL 是可选项，部署和 USB 转发说明见
[几何题方案文档](docs/geometry-research.md)。

## 本地 ONNX 公式模型

资源位于 [app/src/main/assets/models/latex](app/src/main/assets/models/latex/)：
encoder.onnx、decoder.onnx、image_resizer.onnx、tokenizer.json。
随 APK 提供，本地公式识别无需在线 Key、无需使用时下载。

模型约 171 MiB，当前通用 Debug APK 约 303 MiB，实际大小随构建变化。
首次使用会复制到应用私有目录并校验，需为模型副本预留约 180 MB 空间。
ONNX 文件不经 APK 压缩；推理在后台调度，会话/张量/图片使用后释放，并设置取消与时长限制。

[config.json](app/src/main/assets/models/latex/config.json) 记录模型大小、SHA-256、
输入尺寸、归一化、BOS/EOS、最大 token 与时限。
替换模型时必须同步核对权重、词表、配置、输入输出协议和回归样例。
来源和许可见 [模型 README](app/src/main/assets/models/latex/README.md)，保留随附的两份 MIT 许可证。

## 开源选型记录

历史需求参考过 LaTeXSnipper Mobile、OpenMath、OpenScan、Heliotrope/math-agent、
Pix2Text 等方向，**不能据此认为这些项目的代码和功能均已集成**。

公式模块使用 RapidLaTeXOCR 导出的实际 ONNX 权重，Kotlin 推理与预处理在本工程实现。
几何方向已比较 Qwen3-VL、InterGPS、FormalGeo，当前接入在线视觉兼容接口，
用户可按需配置支持该协议的模型；没有将这些仓库或大型视觉权重打包到 Android。
详细取舍、部署与验收建议见 [几何题选型文档](docs/geometry-research.md)。

## 关键代码索引

以下代码路径相对于 app/src/main/java/com/mathhelp/app/：

| 入口 | 文件 |
| --- | --- |
| 页面路由、照片状态、几何页编辑状态 | ui/MathHelpApp.kt |
| 首页、相机、裁剪页 | ui/screens/HomeScreen.kt、CameraScreen.kt、CropScreen.kt |
| 拖动裁剪框、保存结果 | ui/components/CropImageView.kt |
| 模式确认、本地处理、题目校正 | ui/screens/OcrReviewScreen.kt、OcrProcessingScreen.kt、QuestionReviewScreen.kt |
| 本地识别模式调度 | ocr/OnDeviceMathOcr.kt |
| 图像加载与预处理 | ocr/ImagePreprocessor.kt |
| 模型校验与复制 | ocr/FormulaModelAssets.kt |
| ONNX 尺寸调整、编码、解码 | ocr/OnnxFormulaRecognizer.kt |
| 几何原图预览、学段、条件核对 | ui/screens/GeometryReviewScreen.kt |
| 几何提示、解析、解题文字组装 | geometry/GeometryProtocol.kt |
| 在线图片请求与接口调用 | geometry/GeometryVisionRepository.kt |
| 视觉地址与网络错误校验 | geometry/VisionEndpoint.kt |
| 配置页面 | ui/screens/SettingsScreen.kt |
| DeepSeek / 视觉配置读写 | data/AppSettings.kt、data/GeometrySettings.kt |
| DeepSeek 接口与解题提示 | data/remote/DeepSeekApi.kt、DeepSeekRepository.kt |
| JSON 解析与结果卡片 | data/remote/SolutionParser.kt、ui/screens/SolutionScreen.kt |

解题字段：answer、methods（title + steps）、verification、confidence。
几何识别字段：question、target、conditions（statement + evidence）、uncertain；
证据只接受 text 或 marker，不能把纯外观推断当作明确条件。

## 构建与安装

Android Studio 打开工程，配置 JDK 17 和 Android SDK 35，等待 Gradle Sync。

```sh
./gradlew assembleDebug
./gradlew assembleDebugAndroidTest
```

依赖已缓存可加 --offline；首次构建或依赖不完整时需要联网。
本工作区曾成功使用的命令如下，其他电脑替换为自己的路径：

```sh
JAVA_HOME=/home/yang/jdk-17.0.2 \
PATH=/home/yang/jdk-17.0.2/bin:$PATH \
GRADLE_USER_HOME=/home/yang/.gradle \
./gradlew assembleDebug assembleDebugAndroidTest --offline
```

产物：

- 主包：app/build/outputs/apk/debug/app-debug.apk。
- 设备测试包：app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk。

连接手机，先确认目标状态为 device；多个设备时用 -s 指定序列号：

```sh
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

列表为空或 unauthorized 时先处理调试连接/授权。
编译通过、USB 可见、安装成功是不同结果，只有安装返回 Success 才记录安装完成。

## 已有验证记录与回归入口

| 检查 | 已有记录 / 范围 |
| --- | --- |
| 主包与 Android 测试包 | 最近在线几何配置修改后离线构建通过 |
| 公式真实模型 | SHA-256、协议及双曲线样例桌面推理通过；Python Runtime 1.24.1 |
| Kotlin 预处理 | 空白拒绝、去白边、32 对齐、反色、归一化、尺寸边界通过 |
| 几何协议 | JSON、证据、待核实项、缺字段/null/截断拒绝、三学段、图文序列化通过 |
| 视觉配置 / 错误提示 | 地址、模型、HTTPS、错误完整请求路径及 DNS/超时/连接/证书错误映射通过 |
| 本机 HTTP 回归 | 实际 Retrofit 路径、图片体、授权、响应与 401 检查通过；未调用收费服务 |
| Android 完整 ONNX 回归 | 测试包已编译，未确认成功执行 |
| 真实在线几何识图 | 尚未配置真实服务验证，三学段准确率与响应时间待验收 |
| 最近手机安装 | 曾因 ADB 未找到可调试设备而未完成，无成功安装记录 |

历史说明曾反馈基础拍照/OCR/解题流程在设备上可运行，不能据此把所有新增功能写成真机已验证。

现有验证入口：

- [check_formula_models.py](scripts/check_formula_models.py)：Python 3.11+，依赖兼容版本的 onnxruntime>=1.19.2、numpy、Pillow；运行 python scripts/check_formula_models.py。
- [CheckFormulaPreprocessor.java](scripts/CheckFormulaPreprocessor.java)：直接验证编译后的 Kotlin 类，需要生产编译目录与 kotlin-stdlib 类路径。
- [CheckGeometryProtocol.java](scripts/CheckGeometryProtocol.java)：需要生产编译目录及 Kotlin/Moshi/OkHttp/Retrofit/协程依赖，运行本机临时 HTTP 服务。
- [FormulaSmokeInstrumentation.kt](app/src/androidTest/java/com/mathhelp/app/ocr/FormulaSmokeInstrumentation.kt)：直接调用 Android 生产代码，验证预处理和 ONNX 公式推理。

设备测试需构建并安装主包和测试包：

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.mathhelp.app.test/com.mathhelp.app.ocr.FormulaSmokeInstrumentation
```

桌面 Runtime 与 Android Runtime 版本不同，桌面模型检查不能替代手机回归。
后续测试记录实际日期、命令/环境、结果和未覆盖范围，不覆盖历史证据。

## 更新记录

以下回填已有开发记录；早期未单独记录确切日期的事项不编造日期。

### 2026-12-06：文档整理与维护规则

- 统一整理功能、流程、配置优先级、代码索引、构建安装、验证与历史记录。
- 区分已实现、已验证、待验证；纠正“多解法卡片仍待开发”和“全部功能已通过设备测试”的旧说明。
- 建立后续所有新增、修改、修复同步维护 README 的约定。
- 本次仅修改文档及协作说明，检查链接/入口一致性，不重新构建 APK。

### 2026-12-06：在线视觉模型与网络流程调整

- 按用户联网使用场景，几何识别直接调用用户配置的在线 API，无需自行部署。
- 设置页并列展示解题/视觉模型，各自填写地址、模型 ID 和 Key，保存即生效。
- 视觉默认地址和模型留空，增加独立配置示例并忽略真实配置文件。
- 几何页移除本地 OCR 替代入口及额外发送勾选，点击在线识别才发送图片。
- 增加网络状态权限、断网检查、地址校验和网络/授权/配额等中文提示，不自动降级为本地 OCR。
- 验证：主包/测试包编译、地址与错误映射、几何协议、本机 Retrofit HTTP 回归通过；真实视觉 API 待验证。

### 2026-12-06：小学 / 初中 / 高中几何题入口

- 调研 Qwen3-VL、InterGPS、FormalGeo，适配在线图文接口。
- 新增几何路由、三学段选择、原图对照、图片请求与条件 JSON 解析。
- 区分题干、目标、明确条件和待核实项；人工核对后交给 DeepSeek，按学段组织解题提示。
- 增加彩色标记保留、图片压缩、取消、错误提示与页面编辑状态恢复。
- 增加视觉配置与选型文档；没有集成 FormalGeo 证明器或 InterGPS 研究流程。
- 初版曾有本地文字辅助按钮，已被同日后续在线调整移除；当前行为以上一条为准。

### 2026-12-01：公式 ONNX 模型与预处理

- 打包编码器、解码器、尺寸调整模型与词表，实现本地 LaTeX 识别。
- 增加模型配置、完整性校验、私有缓存、CPU 推理与资源释放。
- 加入受控加载、方向校正、灰度/对比度、去白边、缩放、填充与归一化。
- 确认页增加文字/公式模式，移除固定的 OCR 72% 置信度，提示人工核对。
- 修正解码器词表检查以兼容输出头未使用槽位，新增公式样例及预处理回归。
- 验证：编译、桌面真实权重样例、Kotlin 预处理通过；设备测试包已编译，真机执行未确认。

### 2026-12-01：拍照居中、裁剪与本地选图

- 修复拍照容器未占满宽度导致按钮偏左的问题。
- 新增拍照后裁剪、拖动四角及整体移动裁剪框，再进入范围确认。
- 首页增加本地选图并复用裁剪/OCR 流程。
- 裁剪处理常见旋转、大图采样以降低内存占用。
- 验证：Debug 编译通过；手机布局与触摸效果需按实际设备验收。

### 早期记录：日期未单独记录

- 搭建 Kotlin/Compose、CameraX、ML Kit OCR、人工校正和 DeepSeek 解题流程。
- 增加 deepseek.properties 默认值与应用内配置。
- 配置 Moshi KotlinJsonAdapterFactory 支持 Kotlin 请求模型，处理 Retrofit 无法创建 @Body converter 的问题。
- 实现结构化解题 JSON、SolutionParser、最终答案、多解法卡片、检查/置信信息与解析错误原文页。
- 工程和应用显示名称改为“数学派”，保留工作目录与 com.mathhelp.app 包名。

## 已知限制与待办

1. 真实视觉 API 和三学段代表性题目联调：模糊标注、空间投影、条件不足与多解法质量。
2. 公式 ONNX 的手写、低清照片、整页识别准确率尚无保证。
3. 透视校正、自动纠偏、整页布局、多题分割、多页试卷管理尚未实现；目前仅矩形裁剪。
4. SymPy 校验与 FormalGeo 形式化证明尚未接入；verification 是模型说明，不是机器证明。
5. Room 依赖已声明，但历史数据库、DAO、浏览检索页面尚未实现。
6. 多供应商私有协议适配、多配置档案管理尚未实现；目前解题/视觉各有一套可编辑兼容配置。
7. 优化模型包体积、手机内存、速度，补充实际设备回归。
8. 正式发版按策略更新 versionCode/versionName，记录构建、安装和回归结果。

## 文档维护约定

每次新增功能、修改已有行为或修复 bug，交付前必须同步维护 README：

1. 更新当前功能和相关流程，明确本地/在线边界、真实界面入口。
2. 追加实际日期的更新记录，说明新增/修改/修复、涉及模块和配置/迁移事项。
3. 依赖、模型、API 或资源变化时同步维护示例、代码索引和专题文档。
4. 只记录实际执行的验证，标注未执行/未覆盖部分；不把编译、模拟接口或桌面检查写成真机/模型效果验收。
5. 完成项从待办移除；行为改变保留历史，当前功能写清最终状态。
6. 专题可放在 docs/，README 必须保留功能摘要、配置入口、更新记录与链接，不只留在对话里。
7. 不写真实 Key、私有请求、学生图片等敏感内容；检查文档本地链接与代码入口是否存在。

每条记录建议包含：日期、类型、行为变化、影响模块、配置/迁移、已执行验证、未验证范围。
后续开发者和自动化助手也应遵守根目录 [AGENTS.md](AGENTS.md)。
