# 几何题开源方案选型与接入

调研日期：2026-12-06。依据下列官方 GitHub README 与部署说明核对，
未用 GitHub 星标数代替效果测试，也未宣称存在覆盖所有学段的离线手机几何识别器。

| 项目 | 已核对的能力与运行方式 | 本工程取舍 |
| --- | --- | --- |
| [Qwen3-VL](https://github.com/QwenLM/Qwen3-VL) | 开放视觉语言模型，支持 OCR、空间理解、STEM 图文推理；提供 vLLM/SGLang OpenAI 风格部署示例，包含 2B/4B/8B 等规模 | 选择其图文接口做题干与图形条件转录。手机保留图片预处理、人工校正与学段选择，推理由自建或兼容视觉服务承担 |
| [InterGPS](https://github.com/lupantech/InterGPS) | Geometry3K 数据、文字解析、图形解析和符号几何推理的研究完整流程，README 依赖 torch 1.7.1 / transformers 4.8.2 | 参考“图文→条件→推理”设计；没有直接移植旧检测/英文数据流程到 Android，也没有复制其代码 |
| [FormalGeo](https://github.com/FormalGeo/FormalGeo) | 平面几何形式化表示、构造与推理；需要形式语言/公理系统输入，不直接替代中文照片识别 | 保留作为以后形式化验证的候选，本次没有集成、没有声称通过 FormalGeo 验证 |

选择理由是工程可部署性和现有 DeepSeek 流程兼容性，不等于已经验证 Qwen3-VL
对中国小学/初中/高中所有题型的识别准确率。三学段提示覆盖：小学周长面积体积、
初中全等相似勾股与圆、高中解析/立体几何与向量。最终效果取决于具体视觉权重、
图片和人工校正，尤其不能把看似平行/垂直/等长当作已知条件。

本次只新增自行实现的 Android 适配与提示协议，未将上述仓库代码或大型视觉权重
打包进 APK。使用模型或部署其服务时，请遵守所选权重和推理框架的许可证。

## 已实现的数据流

拍照/选图 → 保留一道题的完整题干和图形 → “几何题”模式 → 选择小学/初中/高中
→ 点击在线识别发送到用户配置的视觉服务 → 图片方向校正、保留彩色标记、尺寸限制、JPEG
→ OpenAI chat/completions 的 image_url + text 消息 → 严格解析条件 JSON
→ 原图对照、编辑、明确勾选核对 → 文字条件提交 DeepSeek → 多解法结果页。

模型需输出 question、target、conditions、uncertain；条件证据只接受 text/marker。
图中不确定关系保留在“待核实”部分；DeepSeek 提示明确禁止把它们当作前提。
证据标签仍是模型输出，需人工核对，不是形式化正确性的证明。

几何题识别现以在线视觉 API 为主。用户不必部署模型，可直接配置提供图片输入能力的
OpenAI 兼容服务商。配置入口与 DeepSeek 并列，模型及 Key 相互独立。
断网会明确提示联网后重试，服务失败不会自动降级为本地 OCR。

## 在线 API 配置（常规使用）

在应用“模型配置”中填写“在线视觉识别模型（几何题）”的三项内容：

1. Base URL：服务商提供的兼容 API 根路径，不包含 /chat/completions。
2. 模型名称：服务商实际提供的模型 ID，需支持 image_url 图片消息。
3. API Key：该视觉服务自己的 Key，可与 DeepSeek 使用不同服务商。

保存即可生效，不需要重新安装应用；服务商原生私有协议尚不支持，需使用其
OpenAI 兼容入口。不会自动向任何预设云地址发送图片。
断网、DNS/连接失败、超时、证书失败和 HTTP 授权/配额错误分别显示可操作提示。

## 自建服务（可选）

官方部署参考：
https://github.com/QwenLM/Qwen3-VL#deployment

在独立的、具有模型所需 GPU/显存和 CUDA 环境的电脑/服务器安装 vLLM；
Qwen 官方 README 要求支持 Qwen3-VL 的 vLLM>=0.11.0。
下面是单卡模型的启动示例，实际显存取决于权重精度、图片与上下文：

```sh
vllm serve Qwen/Qwen3-VL-8B-Instruct \
  --served-model-name Qwen/Qwen3-VL-8B-Instruct \
  --host 127.0.0.1 --port 8000 --max-model-len 8192
adb reverse tcp:8000 tcp:8000
```

手机 Debug 版中配置：

```properties
baseUrl=http://127.0.0.1:8000/v1/
model=Qwen/Qwen3-VL-8B-Instruct
apiKey=
```

USB reverse 中 127.0.0.1 会转发到开发电脑；普通局域网连接时，手机上的
127.0.0.1 指手机自己，应改成实际服务端地址并适当配置服务监听。
Release 版要求 HTTPS；HTTP 仅在 Debug manifest 中允许用于本机/局域网调试。
可换其他支持 image_url 的兼容模型，模型名称必须与服务端实际提供的名称一致。

配置位置：应用设置的“几何题视觉服务”，或复制根目录
geometry.properties.example 为 geometry.properties 后重新编译。
此配置与 deepseek.properties/API Key 独立，默认地址为空，不自动访问任何云服务。

本轮没有启动/下载 Qwen 视觉服务，因为当前未提供部署环境或可用服务地址。
Android 入口及协议可以编译验证；实际图形识别效果、三学段准确率和响应时间
仍需用自己的服务与题目测试。Qwen 仅负责转录、DeepSeek 负责解答，尚无自动定理验证。

## 验收建议

用小学面积题、初中三角形角度题、高中圆锥曲线/立体几何题分别对照原图核验；
再测试没有垂直标记但看似直角的图、模糊数字、条件缺失、错误 key、服务离线、
取消请求与返回修改。检查不确定项没有被悄悄转成已知条件。

scripts/CheckGeometryProtocol.java 直接调用编译后的生产 Kotlin 类，验证：
结构化响应、非法证据、空目标、缺字段/null/截断 JSON、三学段提示、图文请求序列化、
兼容返回的解析。该测试不需要真实密钥，也不向外发送图片，不代表模型效果测试。

本轮验证已通过：Debug 主 APK、Android 测试 APK 编译；上述生产协议回归；
本机临时 HTTP 服务上的真实 Retrofit 调用（/v1/chat/completions 路径、
图文消息体、授权头、响应解析与 HTTP 401）。测试没有调用真实视觉模型，
尚不能作为小学/初中/高中真实题目效果验收。
