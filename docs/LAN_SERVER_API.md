# 局域网翻译服务 API 文档

> 适用版本：HyTrans **1.12.8**（versionCode 64） / VoxTrans **1.7.8**（versionCode 54）
> 实现基线：2026-12-28（可选 API Key、VoxTrans `/v1/chat/completions` 翻译包装、统一 SSE/错误码、WebUI 优化）
> 相关文档：[LAN_SERVER_DESIGN.md](LAN_SERVER_DESIGN.md)、[ARCHITECTURE.md](ARCHITECTURE.md)

局域网翻译服务在 App 的「设置 → 局域网翻译服务」中开启（一个开关同时启用 **WebUI** 与 **API**）。开启后服务运行在前台服务中，App 切后台或息屏后仍可访问（依赖系统/厂商后台策略）。

- 默认端口：**HyTrans `8080`** / **VoxTrans `8081`**（可改，1024–65535）
- 鉴权：**默认免鉴权直连**；可在设置页开启「访问保护（可选 API Key）」，开启后 `/v1/*` 需要密钥，WebUI、`/health`、`/openapi.json` 保持公开
- 访问范围：仅同一 Wi-Fi/热点局域网内可访问；服务默认关闭、首次开启需风险确认
- 传输：HTTP 明文（局域网内）

---

## 1. 版本能力差异

| 能力 | HyTrans | VoxTrans |
|---|---|---|
| 模型 ID | `hy-mt3` | `voxnexus-mt` |
| 目标/源语言 | 78 种（`source` 可 `auto`） | 33 种（`/v1/translate` 必须显式 `source` 且 ≠ target；`chat/completions` 包装模式可推断） |
| 风格 `style` | 支持 `general` / `legal` / `business` / `casual` / `academic` / 自定义 ≤32 字符 | 仅支持缺省或 `general` |
| 术语表 `glossary` | 支持 ≤40 条 | 不支持 |
| 流式 `stream` | 支持 | 支持 |
| 批量 `text` 数组 | 支持 ≤8 条、总 ≤8000 字符 | 支持 ≤8 条、总 ≤4000 字符 |
| 单条文本上限 | 4000 字符 | 2000 字符 |
| 生成总超时 | 60 s | 120 s |
| OpenAI 兼容 `/v1/chat/completions` | 支持（直通本机模型生成） | **支持**（翻译包装：messages 文本 → 翻译请求 → OpenAI 兼容响应） |
| WebUI | 支持（含风格 / 术语表） | 支持（33 语言，无风格/术语控件） |

---

## 2. 访问约定

### 2.1 默认免鉴权与可选 API Key

默认关闭访问保护，直接访问即可（请求里的 `Authorization`、`X-API-Key` 会被忽略）：

```bash
curl -s http://192.168.1.23:8080/v1/models
```

在 App「设置 → 局域网翻译服务 → 访问保护（可选 API Key）」开启后：

- 所有 `/v1/*` 必须携带以下任意一种请求头（二选一）：
  - `Authorization: Bearer <key>`
  - `X-API-Key: <key>`
- 密钥格式 `ht_` + 28 位随机字符；App 设置页可复制、重新生成（重新生成后旧密钥立即失效，无需重启服务）。
- WebUI、`/health`、`/openapi.json` 保持公开；WebUI 首次打开会要求输入密钥，仅保存在当前浏览器 localStorage；从 App「复制 WebUI」复制的链接会带 `#key=<key>`（URL fragment 不会发送到服务器，页面读取后立即存入 localStorage 并清除地址栏）。
- 未携带或密钥不匹配返回 `401`，错误码 `unauthorized`，并带 `WWW-Authenticate: Bearer realm="HyTrans"`。
- 开启保护后按来源 IP 限流：每分钟最多 **240 次** `/v1/*` 请求，超限返回 `429 rate_limited` 与 `Retry-After: 10`。

```bash
curl -s http://192.168.1.23:8080/v1/models \
  -H "Authorization: Bearer ht_xxxxxxxxxxxxxxxxxxxxxxxxxxxx"
```

> 安全提示：服务默认关闭；HTTP 明文仅适用于可信局域网。开启 API Key 可防止局域网内未授权设备调用，但无法替代 HTTPS，不要在公共 Wi-Fi 使用，也不要做公网端口映射。

### 2.2 通用限制

| 项目 | 默认 |
|---|---|
| 请求头大小 / 读取超时 | 16 KB / 10 s |
| 请求体大小 / 读取超时 | 256 KB / 15 s |
| 仅支持 `Content-Length`（拒绝 chunked 请求体 → 411） | `Connection: close`，无 keep-alive |
| 并发模型任务 | 1（等待队列 8；满/排队超时返回 429 `busy`） |
| 本地 App 翻译优先 | 本机翻译期间局域网新任务排队；执行中未输出时被抢占返回 503 `preempted_by_local`；已输出最多等待 5 秒后抢占 |
| 空闲自动停止 | 默认 30 分钟无 `/v1/*` 请求后停止（设置页可关闭） |
| API Key 开启后限流 | 每 IP 240 次/分钟（固定窗口） |

### 2.3 统一错误格式

所有 JSON 接口的错误响应与 SSE `error` 事件使用同一错误对象：

```json
{"error":{"code":"preempted_by_local","type":"service_unavailable_error","message":"本机正在翻译，请稍后重试","retryable":true}}
```

- `code`：机器可读错误码（见下表）；批量请求失败可能附带 `"index": 0`。
- `type`：稳定错误类别：`invalid_request_error`（4xx 参数错误）、`authentication_error`（401）、`not_found_error`（404）、`rate_limit_error`（429）、`service_unavailable_error`（503）、`timeout_error`（504）、`server_error`（5xx 其他）。
- `retryable`：布尔值，表示客户端可原样重试；可重试错误同时带 `Retry-After` 响应头（429/503/504）。
- SSE `error` 事件额外带 `retryAfterMs`（建议重试等待毫秒数）；VoxTrans 的 chat SSE 在错误对象之后发送 `data: [DONE]`。

| HTTP | code | 场景 |
|---|---|---|
| 400 | `invalid_request` / `invalid_json` / `unsupported_language` / `unsupported_source` / `unsupported_parameter` / `stream_batch_unsupported` | 参数错误（含 chat 消息/目标语言推断失败） |
| 401 | `unauthorized` | 开启 API Key 后未提供或密钥错误 |
| 404 | `not_found` | 路径或模型不存在 |
| 405 | `method_not_allowed` | 方法不支持 |
| 411 | `length_required` | 缺少 `Content-Length` 或使用 `Transfer-Encoding: chunked` |
| 413 | `payload_too_large` / `text_too_long` / `batch_too_large` | 请求体/文本/批量超限 |
| 429 | `busy` / `rate_limited` | 队列满或排队超时（`Retry-After: 1`）/ 超过每 IP 限流（`Retry-After: 10`） |
| 500 | `internal_error` | 网关内部错误 |
| 502 | `upstream_error` | 模型/上游推理错误 |
| 503 | `service_unavailable` / `engine_not_ready` / `preempted_by_local` / `cancelled` | 服务停止中、引擎未就绪、被本机翻译抢占（`Retry-After: 1`） |
| 504 | `timeout` | 生成或上游超时（`Retry-After: 2`） |

### 2.4 统一 SSE 约定

`/v1/translate`（`stream:true`）与 VoxTrans 包装的 `/v1/chat/completions`（`stream:true`）响应头均为 `Content-Type: text/event-stream; charset=utf-8`、`Cache-Control: no-cache`，帧以 `\n\n` 分隔，长时间无输出每 10 s 发送注释心跳 `: ping`。

`/v1/translate` 流式事件：

| event | data |
|---|---|
| `start` | `{"model":"hy-mt3","source":"auto","target":"en"}` |
| `delta` | `{"text":"Hello"}` |
| `done` | `{"translation":"Hello","elapsedMs":912,"usage":{...}}` |
| `error` | `{"error":{"code":"preempted_by_local","type":"service_unavailable_error","message":"...","retryable":true},"retryAfterMs":1000}` |

---

## 3. 接口

### 3.1 `GET /health`

公开接口，用于探活与 WebUI 状态胶囊：

```json
{"ok":true,"variant":"hymt","version":"1.12.0","model":"hy-mt3","ready":true,"localBusy":false,"queue":0,"active":0,"authRequired":false}
```

- `authRequired` 表示当前是否开启了 API Key 访问保护。
- `localBusy=true` 表示本机 App 正在翻译，此时局域网任务会排队/被抢占，客户端应做好重试。
- 服务未运行时连接被拒绝。

### 3.2 `GET /v1/models` 与 `GET /v1/models/{id}`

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
    "chatWrapper": false,
    "styles": ["general", "legal", "business", "casual", "academic"],
    "maxGlossary": 40,
    "maxTextChars": 4000,
    "maxBatch": 8,
    "maxTotalChars": 8000
  },
  "languages": [{"code": "zh-CN", "name": "简体中文"}, {"code": "en", "name": "英语"}]
}
```

- VoxTrans：`data[0].id="voxnexus-mt"`、`owned_by="voxnexus"`、`sourceAuto=false`、`style=false`、`glossary=false`、`chatCompletions=true`、`chatWrapper=true`、`styles=[]`、`maxGlossary=0`、`maxTextChars=2000`、`maxTotalChars=4000`，`languages` 33 项。
- 开启 API Key 后，`/v1/models` 与 `/v1/models/{id}` 同样需要鉴权；WebUI 通过该接口获取能力与语言表。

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

非流式响应（单条）：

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

流式响应事件见 2.4。

### 3.4 `POST /v1/chat/completions`

两种模式下 `model` 必须为空或等于各自模型 ID（`hy-mt3` / `voxnexus-mt`）；不支持 `tools`、`functions`、`web_search_options` 与 `n>1`（返回 400 `unsupported_parameter`）；参数或推理错误按 2.3 统一错误格式返回。

#### HyTrans：直通本机模型

请求 `messages` 会透传给本机 llama-server，`stream` 缺省 `false`；`max_tokens` / `max_completion_tokens` 限制在 1–2048。适合对话式调用或自定义提示词的翻译。非流式响应为标准 `chat.completion`（含 `choices[0].message.content` 与 `usage`）；流式响应为标准 `chat.completion.chunk` 序列，末尾 `data: [DONE]`。

#### VoxTrans：翻译包装

VoxTrans 的模型不是通用对话模型，`/v1/chat/completions` 作为**仅翻译**的 OpenAI 兼容包装：

1. 提取 `messages` 中所有 `role=user` 的文本作为待翻译内容（支持字符串或 `[{type:"text",text:"..."}]` 分段）；`role=system/developer` 用于推断目标语言；忽略 `assistant`。
2. 确定语言优先级：
   - **显式非标准字段**（优先级最高）：请求体可加 `target`、`source`（语言代码或英文/中文语言名，如 `"en"` / `"English"` / `"简体中文"`）。
   - **从 system 指令推断目标语言**：支持 `Translate to English`、`Translate the following into Simplified Chinese`、`翻译成日语`、`目标语言：fr`、`target language: German`、`"target":"ja"` 等写法。
   - **源语言推断**：未给 `source` 时按字符集推断（日文假名→`ja`、韩文→`ko`、西里尔→`ru`、阿拉伯→`ar`、CJK→`zh-CN`、拉丁→`en` 等）；若与目标相同则自动纠正为不同语种。
3. 正文提取：若 system 已给出翻译指令，则 user 整段视为待翻译正文；否则从 user 消息剥离常见指令外壳：
   - `Translate "hello" to French. Output only the translation.` → 只翻译 `hello`
   - `Translate the following to French:\nHello world` → 只翻译 `Hello world`
   - `Translate to English: Hello` → 只翻译 `Hello`
4. 交给 Vox 现有分片/拼接管线翻译（复用 `/v1/translate` 的 2000 字符上限、120 s 超时与错误码），返回标准 OpenAI 响应结构（`id`、`object`、`created`、`model="voxnexus-mt"`、`choices`、`usage`）。
5. 响应头 `X-Translation-Source` / `X-Translation-Target` 返回实际使用的源/目标语言，便于调试。

非流式请求示例：

```bash
curl -s http://192.168.1.23:8081/v1/chat/completions \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <YOUR_API_KEY>" \
  -d '{
    "model": "voxnexus-mt",
    "messages": [
      {"role": "system", "content": "Translate to English"},
      {"role": "user", "content": "你好，世界"}
    ],
    "stream": false
  }'
```

响应：

```json
{
  "id": "chatcmpl-1766912345678",
  "object": "chat.completion",
  "created": 1766912345,
  "model": "voxnexus-mt",
  "choices": [{
    "index": 0,
    "message": {"role": "assistant", "content": "Hello, world"},
    "finish_reason": "stop"
  }],
  "usage": {"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0}
}
```

流式（`stream:true`）响应为 `chat.completion.chunk`，首个 chunk 带 `delta.role="assistant"`，后续 chunk 带 `delta.content`，结束时带 `finish_reason:"stop"` 的 chunk，随后 `data: [DONE]`。流中错误示例：

```
data: {"error":{"code":"preempted_by_local","type":"service_unavailable_error","message":"本机正在翻译，请稍后重试","retryable":true}}

data: [DONE]
```

> 说明：VoxTrans 包装模式不维护多轮对话上下文（每次把 messages 里的 user 文本视为待翻译内容），也不执行工具调用；需要多轮对话请使用 HyTrans。仅提供 OpenAI 常见字段兼容，详见 `/openapi.json`。

### 3.5 `GET /openapi.json`

公开的 OpenAPI 3.0.3 描述，包含 `/health`、`/v1/models`、`/v1/translate`、`/v1/chat/completions` 路径与两个可选安全方案（`bearerAuth`、`apiKeyAuth: X-API-Key`），以及统一错误 envelope 说明。

### 3.6 翻译与 chat 调用示例

```bash
# 1) 文本翻译
curl -s http://192.168.1.23:8080/v1/translate \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <YOUR_API_KEY>" \
  -d '{"text":"你好，世界","target":"en"}'

# 2) 流式翻译（SSE：start / delta / done / error）
curl -N -s http://192.168.1.23:8080/v1/translate \
  -H "Content-Type: application/json" \
  -d '{"text":"你好，世界","target":"en","stream":true}'

# 3) 批量翻译
curl -s http://192.168.1.23:8080/v1/translate \
  -H "Content-Type: application/json" \
  -d '{"text":["你好","世界"],"target":"en"}'

# 4) HyTrans chat/completions
curl -s http://192.168.1.23:8080/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"model":"hy-mt3","messages":[{"role":"user","content":"请把这句话翻译成英文：你好，世界"}],"stream":false}'

# 5) VoxTrans chat/completions（翻译包装）
curl -s http://192.168.1.23:8081/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"model":"voxnexus-mt","messages":[{"role":"user","content":"Translate \"hello\" to French."}]}'
```

> 未开启访问保护时可省略 `Authorization` 头。错误重试建议：仅当 `error.retryable=true` 时重试，优先等待 `Retry-After`（秒）或 SSE `retryAfterMs`；`401` 不要重试，应更新密钥。

---

## 4. WebUI 说明

- 地址：`http://<设备IP>:<端口>/`，由 App 直接提供静态资源，不依赖外网；品牌色随版本切换（HyTrans 墨玉青 / VoxTrans 雾海蓝）。
- 顶部状态胶囊通过 `/health` 每 4 秒刷新：模型就绪 / 本机占用中 / 排队 N · 处理中 / 模型未就绪 / 需要 API Key / 无法连接服务。
- 开启访问保护后，首次打开会显示 API Key 验证卡片；密钥仅保存在当前浏览器，验证成功后所有 `/v1/*` 请求自动带 `Authorization: Bearer`。
- 流式输出逐段渲染并显示「生成中… / 完成 · 耗时 / 已停止」状态；「复制」始终复制当前完整译文。
- 翻译选项（仅 HyTrans）：可折叠面板中选择翻译风格（通用/法律合同/商务公文/日常口语/学术论文），或填写术语表（每行 `原文=译文`，最多 40 条，也支持 `原文=>译文` 或制表符分隔）。
- 本机占用/排队保护：遇到 `503 preempted_by_local`、`429 busy`、`503 engine_not_ready`、`504 timeout` 或可重试 SSE error 且尚未输出内容时，自动提示并在建议等待后最多重试 2 次；仍失败时给出中文原因而非原始错误码。
- API 调用示例面板展示 `/v1/translate` 与 `/v1/chat/completions` 的 curl 示例（可复制），并链接 `/openapi.json`；示例中的密钥用 `<YOUR_API_KEY>` 占位。
- 移动端适配：`viewport-fit=cover`、安全区底部留白、触摸目标 ≥42px、小屏下拉与 textarea 自动放大防 iOS 聚焦缩放。

---

## 5. 与旧版（1.11.13 / 1.6.13）的差异

| 项目 | 旧版 | 新版（1.12.0 / 1.7.0） |
|---|---|---|
| 鉴权 | 永久免鉴权，请求头会被忽略 | 默认免鉴权；可开启 API Key（Bearer / X-API-Key），可重新生成 |
| VoxTrans `/v1/chat/completions` | 501 `unsupported_endpoint` | 翻译包装，OpenAI 兼容响应，可从 system 指令/target 推断语言 |
| `/v1/translate` | 已有 start/delta/done/error | 错误对象新增 `type`、`retryable`，SSE `error` 增加 `retryAfterMs`，可重试错误带 `Retry-After` |
| 限流 | 仅队列容量 | 新增每 IP 240 次/分钟（429 `rate_limited`） |
| 发现能力 | `/health`、`/v1/models` | 增加 `authRequired`、`model`、`chatWrapper`、`styles`、`maxGlossary` 与公开 `/openapi.json` |
| 冒烟脚本 | 断言 Vox chat 返回 501、WebUI 无鉴权元素 | 更新为 Vox chat 200、WebUI 含可选鉴权与状态胶囊、OpenAPI 可访问 |