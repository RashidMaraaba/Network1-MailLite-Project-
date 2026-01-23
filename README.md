

# 📧 MailLite: High-Performance Network Mail System

A scalable Java application demonstrating advanced networking concepts and concurrent programming.

## 📡 Protocol & Concurrency Design
### 🔄 Hybrid Transport Layer (TCP + UDP)
This project implements a custom Application Layer protocol over two transport mechanisms:
1.  **TCP (Reliable):** Used for critical commands (`LOGIN`, `SEND`, `LIST`). It guarantees packet ordering and delivery, ensuring no email text is lost or corrupted during transmission.
2.  **UDP (Fast/Asynchronous):** Used for the **Notification Service**. Since dropped packets are acceptable for real-time alerts, UDP provides a lightweight, low-latency channel to "ping" clients instantly when new mail arrives.

### 🧵 Multi-Threading & Synchronization
The server employs a **Thread-per-Client** architecture.
* **Concurrency:** A `ServerSocket` listener spawns a new worker thread (`TcpProtocolHandler`) for each incoming connection, allowing non-blocking I/O for multiple simultaneous users.
* **Data Safety:** Shared resources (like mailbox files) are accessed using synchronized methods to prevent race conditions during concurrent writes.
