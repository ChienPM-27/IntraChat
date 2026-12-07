# IntraChat authentication (Hybrid P2P)

## Run (trusted LAN only)
1. Build with Java 21: `mvnw.cmd clean package`.
2. Start account server: `powershell -ExecutionPolicy Bypass -File run-server.ps1` (TCP 9090, SQLite data/intrachat-server.db).
3. Run the normal desktop launcher (run.ps1 or java -jar target/intrachat-0.1.0-SNAPSHOT.jar).
4. Enter the server's LAN IPv4 and port, register a username/display name/password, then log in.
5. In the Messenger menu **Tài khoản**, open **Danh bạ người dùng**; search/filter and select an online user to connect. Logout returns to the login window.
6. For multiple clients on one machine use distinct accounts. Listener ports are assigned dynamically. For physical LAN, permit incoming TCP on the server and client listener ports in Windows Firewall as appropriate.

## Architecture
SQLite persists account UUID, case-insensitive username, display name, salted PBKDF2-HMAC-SHA256 password hash and creation time. Sessions and endpoints are held in RAM and reset on server restart; one active session per account. Auth requests use length-prefixed UTF-8 JSON over TCP, with a short-lived connection for each request. Polling every 3 seconds refreshes presence/directory; inactive sessions expire after 30 seconds. Login creates a token and separate peer key. Peer greetings are checked with the account server. Chat, file, call and group media remain on the existing P2P stack; JSONL is stored by account UUID in data/accounts/<uuid>. Legacy profile history is not automatically migrated or deleted.

## Protocol
REGISTER (username, displayName, password), LOGIN (username, password), LOGOUT (token), HEARTBEAT/LIST (token), ENDPOINT (token, ip, port), VERIFY_PEER (token, userId, peerKey). Responses carry success, error code or result fields. Client polling supplies all other accounts, including offline users. The directory is for viewing/searching/connecting; administrator CRUD is not part of the assignment scope.

## Limitations
This is a learning project, not production authentication. TCP is plaintext, peer keys are reusable for the current session, and there is no TLS, rate limiter, signed handshake or end-to-end encryption. Only use disposable test passwords and a trusted LAN. Do not expose port 9090 to the internet. The legacy testBot/legacyTest JVM properties intentionally retain the old isolated test UI for regression tooling; the normal launcher requires login. The old manual peer UI remains for test compatibility.
