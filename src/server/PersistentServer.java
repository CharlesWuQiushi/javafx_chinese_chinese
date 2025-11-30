// package server;

// import java.io.BufferedReader;
// import java.io.InputStreamReader;
// import java.io.PrintWriter;
// import java.net.ServerSocket;
// import java.net.Socket;
// import java.util.UUID;
// import session.SessionManager;
// import session.Session;
// import core.Location;
// import core.PieceOnBoard;

// /**
//  * 简单的持久 TCP 连接服务器。客户端在建立连接后应先发送一行：
//  * AUTH <token> <session-id>\n
//  * 随后发送命令，例如：MOVE fx fy tx ty\n
//  * 该服务仅为示例，建议把 TLS/HTTPS 放在反向代理层。
//  */
// public class PersistentServer {
//     private final int port;

//     public PersistentServer(int port) {
//         this.port = port;
//     }

//     public void start() throws Exception {
//         ServerSocket ss = new ServerSocket(port);
//         System.out.println("Persistent server listening on " + port);
//         while (true) {
//             Socket sock = ss.accept();
//             new Thread(() -> handle(sock)).start();
//         }
//     }

//     private void handle(Socket sock) {
//         try (BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream()));
//              PrintWriter out = new PrintWriter(sock.getOutputStream(), true)) {
//             String authLine = in.readLine();
//             if (authLine == null || !authLine.startsWith("AUTH ")) {
//                 out.println("ERR missing auth");
//                 return;
//             }
//             String[] parts = authLine.split(" ", 3);
//             if (parts.length < 3) { out.println("ERR bad auth"); return; }
//             String token = parts[1];
//             UUID sessionId = UUID.fromString(parts[2]);
//             UUID uid = AuthService.uuidOfToken(token);
//             if (uid == null) { out.println("ERR unauthorized"); return; }
//             Session s = SessionManager.getSession(sessionId);
//             if (s == null) { out.println("ERR unknown session"); return; }
//             if (!SessionManager.isPlayerInSession(s, uid)) { out.println("ERR not participant"); return; }
//             out.println("OK connected");

//             String line;
//             while ((line = in.readLine()) != null) {
//                 line = line.trim();
//                 if (line.isEmpty()) continue;
//                 if (line.equalsIgnoreCase("PING")) { out.println("PONG"); continue; }
//                 if (line.startsWith("MOVE ")) {
//                     String[] toks = line.split(" ");
//                     if (toks.length != 5) { out.println("ERR bad move"); continue; }
//                     int fx = Integer.parseInt(toks[1]);
//                     int fy = Integer.parseInt(toks[2]);
//                     int tx = Integer.parseInt(toks[3]);
//                     int ty = Integer.parseInt(toks[4]);
//                     PieceOnBoard pob = s.getBoard().at(fx, fy);
//                     if (pob == null) { out.println("ERR no piece"); continue; }
//                     if (pob.getSide() != s.getCurrentSide()) { out.println("ERR not your turn"); continue; }
//                     Object res = s.move(pob, new Location(tx, ty));
//                     if (res instanceof Boolean && !(Boolean)res) out.println("ERR illegal");
//                     else out.println("OK move");
//                     continue;
//                 }
//                 out.println("ERR unknown command");
//             }
//         } catch (Exception e) {
//             e.printStackTrace();
//         }
//     }
// }
