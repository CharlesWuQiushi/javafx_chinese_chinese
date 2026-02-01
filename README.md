# Chinese Chess (Xiangqi)

SUSTech CS109 (Java A) 25 Fall 大作业。基于 Java 的中国象棋对战系统，包含：
- 游戏核心规则引擎（棋盘、棋子、走法、胜负判定）。
- 服务器：HTTP JSON 接口（注册/登录/对局记录）+ TCP JSON 协议（实时对局）。
- 客户端：JavaFX 图形界面，以及可复用的 HTTP/TCP 客户端库。

> 当前实现使用明文 HTTP（未启用 TLS）。


## 架构

### 模块

- **core/**：纯规则引擎与棋局模型。
	- `Board`、`Piece*`、`Move*`、`FENCode` 等实现棋盘与走法。
	- `Verdict` 负责胜负与和棋判断。
- **session/**：对局状态与动作模型。
	- `Session` 管理棋局进行状态、历史记录、悔棋与和棋请求。
	- `Action` 及其子类表示对局动作。
- **server/**：网络服务与持久化。
	- Netty HTTP/TCP 服务器、请求处理器。
	- PostgreSQL 数据访问（用户/对局/动作）。
	- 会话与连接注册表。
- **client/**：与服务器通信的客户端库。
	- `HttpsClient`：注册/登录/历史记录等 HTTP API。
	- `TcpClient`：实时对局 TCP 协议。
- **ui/**：JavaFX 图形界面。
	- FXML + CSS + 控制器（欢迎页、游戏大厅、棋盘）。

### 服务端架构

- **HTTP 服务（端口 8443）**
	- 负责：注册、登录、查询对局列表、获取对局详情。
	- 路由入口：`server.HttpRequestHandler`。
- **TCP 服务（端口 9000）**
	- 负责：实时对局逻辑（创建对局、邀请、走棋、悔棋、和棋、认输）。
	- 入口：`server.TcpCommandHandler`。
- **数据库**
	- PostgreSQL（表：`users`、`sessions`、`actions`）。
	- `server.DatabaseManager` 管理连接与建表。

### 客户端架构

- **GUI 客户端**
	- JavaFX 应用入口：`ui.Main`。
	- 页面流转：欢迎页 → 大厅 → 对局。
- **网络客户端**
	- `client.HttpsClient`：同步 HTTP 调用。
	- `client.TcpClient`：长连接 + 心跳 + 事件回调。
	- UI 监听器：`ui.ClientEventListener`。


## 依赖

### 构建与运行环境

- **JDK 25**（启用 preview 特性）
- **Maven**
- **PostgreSQL**（本地或远程）

### Maven 依赖（参见 `pom.xml`）

- Netty（TCP/HTTP）
- PostgreSQL JDBC
- SLF4J（日志）
- Bouncy Castle（SSL 证书相关，但当前未启用 TLS）
- Jackson（JSON）
- JavaFX（UI）


## 用法

### 服务端启动

默认数据库配置位于 `server.DatabaseManager`。请确保 PostgreSQL 上存在对应用户与数据库，并开放端口。

服务端入口为 `server.ServerMain`，会同时启动 HTTP(8443) 和 TCP(9000)。可选参数：`--https-port <port>`, `--tcp-port <port>`

### 客户端

入口类：`ui.Main`。使用 Maven JavaFX 插件运行 `javafx:run`，或在 IDE 中直接运行 `ui.Main`。

客户端默认连接远程服务器。若本地调试，请将 `client.ServerConfig.USE_LOCAL` 设为 `true`，然后使用本地 8443/9000 端口。

### 客户端接口

#### HTTP 接口（`HttpsClient`）

- `register(username, password, isGuest)`
- `login(username, password)`
- `getSessions(opponent, start, end)`
- `getSessionDetail(sessionId)`

HTTP 端点（POST）：
- `/register`
- `/login`
- `/sessions`
- `/session`

返回 JSON 包含 `success` / `error` 字段。

#### TCP 接口（`TcpClient`）

典型流程：
1. `connect(token)` 建立连接并鉴权。
2. 创建/加入对局：`createPending`、`invite`、`joinPending`。
3. 对局中：`move`、`undo`、`requestDraw`、`replyDraw`、`resign`。
4. 同步状态：`getState`。

服务端返回事件：
- 连接类：`CONNECTED`、`RECONNECT_STATE`、`ERROR`、`PONG`。
- 邀请/准备类：`SESSION_CREATED`、`SESSION_INVITE`、`PLAYER_READY_SET`…
- 对局类：`GAME_START`、`MOVE`、`UNDO`、`DRAW_REQUEST`、`DRAW_REPLY`、`RESIGN`、`GAME_END`。

事件在 `TcpClient.EventHandler` 回调中分发，GUI 使用 `ClientEventListener` 做 UI 更新。

## Contributors

[Chengrui ZHANG](https://mirrors.sustech.edu.cn/git/12410104) & [Qiushi WU](https://mirrors.sustech.edu.cn/git/12511920).