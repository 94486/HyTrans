# 局域网翻译服务 API 文档

> 适用版本：HyTrans **1.10.0**（versionCode 41） / VoxTrans **1.5.0**（versionCode 31）
> 实现基线：2026-12-25 局域网翻译服务（HyTrans 1.10.0 / VoxTrans 1.5.0）
> 相关文档：[LAN_SERVER_DESIGN.md](LAN_SERVER_DESIGN.md)、[ARCHITECTURE.md](ARCHITECTURE.md)

局域网翻译服务在 App 的「设置 → 局域网翻译服务」中开启（一个开关同时启用 **WebUI** 与 **API**）。开启后服务运行在前台服务中，App 切后台或息屏后仍可访问（依赖系统/厂商后台策略）。

- 默认端口：**HyTrans `8080`** / **VoxTrans `8081`**（可改，1024–65535）
- 鉴权：`Authorization: Bearer <token>` 或 `X-API-Key: <token>`
- Token：设置页卡片中查看/复制/刷新；每个 App 独立生成并持久化（`hy_` / `vx_` 前缀 + 32 位 hex）
- 传输：HTTP 明文（局域网内），仅建议在可信 Wi-Fi/热点使用

---

## 1. 版本能力差异

| 能力 | HyTrans | VoxTrans |
|---|---|---|
| 模型 ID | `hy-mt3` | `voxnexus-mt` |
| 目标/源语言 | 78 种（`source` 可 `auto`） | 33 种（**必须显式 source**，且与 target 不同） |
| 风格 `style` | 支持 `general` / `legal` / `business` / `casual` / `academic` / 自定义 ≤32 字符 | 仅支持缺省或 `general` |
| 术语表 `glossary` | 支持 ≤40 条 | 不支持 |
| 流式 `stream` | 支持 | 支持 |
| 批量 `text` 数组 | 支持 ≤8 条、总 ≤8000 字符 | 支持 ≤8 条、总 ≤4000 字符 |
| 单条文本上限 | 4000 字符 | 2000 字符 |
| 生成总超时 | 60 s | 120 s |
| OpenAI 兼容 `/v1/chat/completions` | 支持 | **不支持**（返回 501） |
| WebUI | 支持 | 支持（33 语言，无风格/术语控件） |

---

## 2. 认证与通用约定

### 2.1 认证

除 `GET /health` 与 WebUI 静态资源（`/`、`/app.js`、`/style.css`）外，所有 `/v1/*` 接口都需要 Token：

```http
Authorization: Bearer hy_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

或：

```http
X-API-Key: hy_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

缺失/错误返回 `401`：

```json
{"error":{"code":"unauthorized","message":"缺少或错误的 Token"}}
```

### 2.2 通用限制

| 项目 | 默认 |
|---|---|
| 请求头大小 / 读取超时 | 16 KB / 10 s |
| 请求体大小 / 读取超时 | 256 KB / 15 s |
| 仅支持 `Content-Length`（拒绝 chunked 请求体 → 411） | `Connection: close`，无 keep-alive |
| 并发模型任务 | 1（等待队列 8；满/排队超时返回 429） |
| 本地 App 翻译优先 | 本机翻译期间局域网新任务排队；执行中未输出时被抢占返回 503；已输出最多等待 5 秒后抢占 |
| 空闲自动停止 | 默认 30 分钟无 `/v1/*` 请求后停止（设置页可关闭） |

### 2.3 错误格式

```json
{"error":{"code":"unsupported_language","message":"不支持的目标语言：xx"}}
```

批量请求失败时可能附带 `"index": 0`（对应 `text` 数组下标）。

| HTTP | code | 场景 |
|---|---|---|
| 400 | `invalid_request` / `invalid_json` / `unsupported_language` / `unsupported_source` / `unsupported_parameter` / `stream_batch_unsupported` | 参数错误 |
| 401 | `unauthorized` / `invalid_token` | 缺少或错误 Token |
| 404 | `not_found` | 路径或模型不存在 |
| 405 | `method_not_allowed` | 方法不支持 |
| 411 | `length_required` | 缺少 `Content-Length` 或使用 `Transfer-Encoding: chunked` |
| 413 | `payload_too_large` / `text_too_long` / `batch_too_large` | 请求体/文本/批量超限 |
| 429 | `busy` | 队列满或排队超时（带 `Retry-After: 1`） |
| 500 | `internal_error` | 网关内部错误 |
| 501 | `unsupported_endpoint` | VoxTrans 调用 `/v1/chat/completions` |
| 502 | `upstream_error` | 模型/上游推理错误 |
| 503 | `service_unavailable` / `engine_not_ready` / `preempted_by_local` / `cancelled` | 服务停止中、引擎未就绪、被本机翻译抢占（可重试） |
| 504 | `timeout` | 生成或上游超时 |

---

## 3. 接口

### 3.1 `GET /health`（无需鉴权）

```json
{"ok":true,"variant":"hymt","version":"1.10.0","ready":true,"localBusy":false,"queue":0,"active":0}
```

服务未运行时连接被拒绝。

### 3.2 `GET /v1/models`

```json
{
  "object": "list",
  "data": [{"id": "hy-mt3", "object": "model", "owned_by": "hytrans"}],
  "variant": "hymt",
  "capabilities": {
    "sourceAuto": true,
    "style": true,
    "glossary": true,
    "stream": true,
    "batch": true,
    "chatCompletions": true,
    "maxTextChars": 4000,
    "maxBatch": 8,
    "maxTotalChars": 8000
  },
  "languages": [{"code": "zh-CN", "name": "简体中文"}, {"code": "en", "name": "英语"}]
}
```

- VoxTrans：`data[0].id = "voxnexus-mt"`、`owned_by = "voxnexus"`、`sourceAuto=false`、`style=false`、`glossary=false`、`chatCompletions=false`、`maxTextChars=2000`、`maxTotalChars=4000`，`languages` 33 项。
- `GET /v1/models/{id}`：按模型 ID 返回单个模型对象（不匹配返回 404）。WebUI 通过该接口获取语言表，无需硬编码。

### 3.3 `POST /v1/translate`

请求字段：

| 字段 | 必填 | 说明 |
|---|---|---|
| `text` | 是 | 字符串，或字符串数组（批量，≤8 条；与 `stream:true` 互斥） |
| `target` | 是 | 目标语言代码（当前版本语言表内） |
| `source` | Vox 必填 | HyTrans 缺省 `auto`，也可为 78 语言之一；Vox 必须为 33 语言之一且 ≠ target（不接受 `auto`） |
| `style` | 否 | HyTrans：`general`（缺省）/`legal`/`business`/`casual`/`academic`/自定义名（≤32 字符）；Vox 仅允许缺省或 `general` |
| `glossary` | 否 | `[{"src":"...","dst":"..."}]`，≤40 条，每项非空且 ≤64 字符；Vox 不支持 |
| `stream` | 否 | 布尔，缺省 `false`；仅单条文本支持 |

非流式响应：

```json
{
  "object": "translation",
  "translation": "Hello",
  "model": "hy-mt3",
  "source": "auto",
  "target": "en",
  "elapsedMs": 812,
  "usage": {"promptChars": 2, "outputChars": 5, "promptTokens": 0, "completionTokens": 0}
}
```

批量响应：

```json
{
  "object": "translation.list",
  "translations": ["Hello", "World"],
  "model": "hy-mt3",
  "source": "auto",
  "target": "en",
  "elapsedMs": 1520,
  "usage": {"promptChars": 5, "outputChars": 10, "promptTokens": 0, "completionTokens": 0}
}
```

流式响应（`Content-Type: text/event-stream`，事件用 `\n\n` 分隔）：

```
event: start
data: {"model":"hy-mt3","source":"auto","target":"en"}

event: delta
data: {"text":"Hello"}

event: done
data: {"translation":"Hello","elapsedMs":912,"usage":{"promptChars":2,"outputChars":5,"promptTokens":0,"completionTokens":0}}
```

出错时：

```
event: error
data: {"error":{"code":"preempted_by_local","message":"本机正在翻译，请稍后重试"}}
```

（SSE 每约 10 秒发送 `: ping` 注释行保持连接并辅助检测断连。）

示例：

```bash
# 非流式
curl -s http://192.168.1.23:8080/v1/translate \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"text":"今天天气很好","target":"en"}'

# 流式
curl -N http://192.168.1.23:8080/v1/translate \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"text":"今天天气很好","target":"en","stream":true}'

# 批量
curl -s http://192.168.1.23:8080/v1/translate \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"text":["你好","世界"],"target":"en"}'

# VoxTrans（必须显式 source）
curl -s http://192.168.1.23:8081/v1/translate \
  -H "Authorization: Bearer $VOX_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"text":"你好","source":"zh-CN","target":"en"}'
```

### 3.4 `POST /v1/chat/completions`（仅 HyTrans）

面向 OpenAI 兼容客户端的透传/包装接口：将 `messages` 原样发往本机 llama-server（模型 `hy-mt3`），网关负责排队、超时、取消与兼容格式转换。

- 请求：标准 OpenAI Chat Completions JSON（`model` 必须为 `hy-mt3` 或省略，`messages` 必填，`stream` 支持）。
- 限制：`max_tokens` 夹取上限 `2048`（`max_completion_tokens` 会映射为 `max_tokens`）；拒绝 `tools`/`functions`/`web_search_options` 与 `n>1`（400 `unsupported_parameter`）；请求体 ≤256KB；总超时 60 秒。
- 非流式响应为标准 `chat.completion` 对象（`choices[0].message.content`、`finish_reason:"stop"`、`usage`）。
- 流式响应为标准 SSE `data: {...}` 的 `chat.completion.chunk`，末尾 `data: [DONE]`；首块带 `delta.role:"assistant"`，最后一块带 `finish_reason:"stop"` 与 `usage`。
- VoxTrans 调用该路径返回 501（`unsupported_endpoint`）。
- 翻译质量取决于调用方发送的 Prompt；使用 `/v1/translate` 才会套用 App 的语言名/术语/风格提示词。

```bash
curl -s http://192.168.1.23:8080/v1/chat/completions \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"model":"hy-mt3","messages":[{"role":"user","content":"Translate to French: hello"}],"max_tokens":64}'
```

OpenAI Python SDK：

```python
from openai import OpenAI
client = OpenAI(base_url="http://192.168.1.23:8080/v1", api_key="hy_xxx")
resp = client.chat.completions.create(
    model="hy-mt3",
    messages=[{"role": "user", "content": "Translate to French: hello"}],
)
print(resp.choices[0].message.content)
```

### 3.5 WebUI

- `GET /`：独立静态页（`assets/serverweb/`，无外部 CDN、不依赖 App 的 WebView 桥）。
- 首次打开输入 Token，或扫码/链接使用 `http://<ip>:<port>/#key=<token>`（页面读取后立即从地址栏清除并只存 `sessionStorage`）。
- 功能：源/目标语言（来自 `/v1/models`）、交换、字符计数、流式翻译、停止、复制译文。
- 因局域网 HTTP 通常不是安全上下文，复制功能在不支持 `navigator.clipboard` 的浏览器中自动回退 `execCommand('copy')`。

---

## 4. API 兼容情况

### 4.1 兼容矩阵

| 接口 / 客户端能力 | HyTrans | VoxTrans | 说明 |
|---|---|---|---|
| 结构化翻译 `/v1/translate`（JSON / SSE / 批量） | 支持 | 支持 | 推荐主接口；双版本字段一致，能力差异见第 1 节 |
| OpenAI `GET /v1/models`、`GET /v1/models/{id}` | 支持 | 支持 | `id` 分别为 `hy-mt3` / `voxnexus-mt` |
| OpenAI `POST /v1/chat/completions`（流式/非流式） | 支持 | 不支持（501） | HyTrans 由 llama-server 透传；Vox 无通用对话能力封装 |
| OpenAI `POST /v1/completions`（旧版补全） | 不支持（404） | 不支持（404） | 未实现；请改用 chat/completions 或 translate |
| OpenAI `embeddings` / `images` / `audio` / `moderations` / `files` / `batches` | 不支持（404） | 不支持（404） | 与翻译服务无关 |
| Function calling / tools / `n>1` | 拒绝（400） | 拒绝（400） | 明确返回 `unsupported_parameter` |
| OpenAI SDK（Python/JS 等）自定义 `base_url` | 兼容 | 仅可调用 `/v1/translate`（SDK 无此原生方法，需自行 HTTP 调用） | `base_url` 填 `http://<ip>:<port>/v1`，`api_key` 填 Token，模型填 `hy-mt3` |
| OpenAI 兼容 GUI/翻译插件（自定义 OpenAI 端点 + 模型 + 关闭工具调用） | 预期兼容 | 不兼容 | 例如沉浸式翻译/Bob/Pot/Chatbox 等由其自带 Prompt 调用 chat/completions；若插件支持自定义 OpenAI 域名与模型即可尝试。未逐一实测，且不会套用 App 的风格/术语提示词 |
| llama.cpp 原生接口 `/completion`、`/slots`、`/props` 等 | 不暴露 | — | 网关仅暴露本文档列出的路径；llama-server 仍只监听 `127.0.0.1` 动态端口 |
| WebUI | 支持 | 支持 | 同一开关、同一端口 |
| CORS 预检 `OPTIONS` | 允许（`*` + 鉴权头） | 允许 | 浏览器扩展等客户端可用，但仍需 Token |
| HTTPS / TLS | 不支持 | 不支持 | 仅局域网明文 HTTP |

### 4.2 兼容性注意点

1. **模型名固定**：OpenAI 兼容调用时 `model` 必须是 `hy-mt3`（或省略）；部分客户端会从 `/v1/models` 读取模型列表，可直接选用。
2. **Token 即 API Key**：任意非空字符串占位不适用，必须使用 App 设置页生成的真实 Token；OpenAI SDK 要求 `api_key` 非空，直接填 Token 即可。
3. **提示词归属**：`/v1/chat/completions` 不会注入翻译指令，调用方（客户端）需自带提示词；只有 `/v1/translate` 使用 App 内 `buildPrompt` 等价逻辑（目标语言显示名、风格、术语表），结果风格最接近 App 内翻译。
4. **不支持的 OpenAI 特性**：工具调用、多返回值（`n>1`）、多模态消息（图片/音频 content 数组）、旧版 completions、embeddings 均不支持或未验证；客户端若强制发送这些字段可能返回 400/404/502。
5. **请求体限制**：`chat/completions` 请求体同样受 256KB 限制；`max_tokens` 上限 2048。
6. **流式格式**：OpenAI 兼容流为 `data: {chunk}\n\n` + `data: [DONE]\n\n`；`/v1/translate` 流为 `event: start/delta/done/error` + `data: {json}\n\n`，请不要把两者混用。
7. **未逐一实测的第三方客户端**：本仓库真机冒烟覆盖 curl 行为（含 401/400/413/501、流式、chat 非流式、后台访问）；具体第三方 GUI/插件的兼容性需按各客户端配置验证（自定义 Base URL、关闭工具调用、选择模型 `hy-mt3`）。

---

## 5. 安全与部署提示

- 默认关闭，冷启动不自动恢复；首次开启有明文 HTTP 风险确认。
- 仅在可信局域网/个人热点使用；不要在公共 Wi-Fi 或路由器端口映射到公网。
- Token 保存在 App 私有存储，日志不记录 Token 与请求正文；刷新 Token 后旧 Token 立即失效。
- 服务端会限制并发、请求体、文本长度与超时，客户端断开或超时会取消上游任务。
- WebUI 仅提供文本翻译，不含历史云同步；历史/剪贴板操作均在本机浏览器内。
