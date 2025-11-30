// package server;

// public class ServerMain {
//     public static void main(String[] args) throws Exception {
//         HttpApiServer http = new HttpApiServer(8080);
//         http.start();

//         PersistentServer ps = new PersistentServer(9000);
//         new Thread(() -> {
//             try { ps.start(); } catch (Exception e) { e.printStackTrace(); }
//         }).start();

//         System.out.println("Servers started. HTTP on 8080, persistent TCP on 9000.");
//     }
// }
