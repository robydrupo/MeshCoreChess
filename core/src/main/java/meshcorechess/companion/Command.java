package meshcorechess.companion;

/** A frame the client sends to the radio (companion protocol commands). */
public sealed interface Command {

    /** CMD_APP_START (1): identifies the app (MyMesh.cpp:1065-1069). */
    record AppStart(String appName) implements Command {
    }

    /** CMD_SEND_TXT_MSG (2): a direct message to a contact, by 6-byte key prefix (MyMesh.cpp:1117-1131). */
    record SendText(byte[] toPrefix, int textType, int attempt, long timestamp, String text) implements Command {
    }

    /** CMD_GET_CONTACTS (4), without the optional "since" (MyMesh.cpp:1229-1238). */
    record GetContacts() implements Command {
    }

    /** CMD_GET_DEVICE_TIME (5) (MyMesh.cpp:1272). */
    record GetDeviceTime() implements Command {
    }

    /** CMD_SYNC_NEXT_MESSAGE (10): the next queued message (MyMesh.cpp:1415). */
    record SyncNextMessage() implements Command {
    }

    /** CMD_RESET_PATH (13): forget a contact's path, so the next message floods (MyMesh.cpp:1308-1313). */
    record ResetPath(byte[] publicKey) implements Command {
    }

    /** CMD_DEVICE_QUERY (22): the protocol version the app speaks (MyMesh.cpp:1045-1046). */
    record DeviceQuery(int appVersion) implements Command {
    }
}
