package meshcorechess.companion;

/** A frame the radio sends to the client: replies to commands and pushes. */
public sealed interface Response {

    /** RESP_CODE_OK (0). */
    record Ok() implements Response {
    }

    /** RESP_CODE_ERR (1) with an ERR_CODE_*. */
    record Error(int code) implements Response {
    }

    /** RESP_CODE_CONTACTS_START (2): total number of contacts. */
    record ContactsStart(long total) implements Response {
    }

    /** RESP_CODE_CONTACT (3) or PUSH_CODE_NEW_ADVERT: one contact (writeContactRespFrame, MyMesh.cpp:171-192). */
    record ContactInfo(byte[] publicKey, int type, int flags, Route route, String name, long lastAdvert,
                       int latMicro, int lonMicro, long lastmod) implements Response {
    }

    /** RESP_CODE_END_OF_CONTACTS (4): the most recent lastmod. */
    record EndOfContacts(long lastmod) implements Response {
    }

    /** RESP_CODE_SELF_INFO (5), reply to APP_START (MyMesh.cpp:1071-1106). */
    record SelfInfo(int type, int txPower, int maxTxPower, byte[] publicKey, int latMicro, int lonMicro,
                    int multiAcks, int advertLocPolicy, int telemetry, int manualAdd, long freqKhz, long bwHz,
                    int sf, int cr, String name) implements Response {
    }

    /** RESP_CODE_SENT (6): the message went out; the ACK to expect and how long to wait (MyMesh.cpp:1157-1161). */
    record Sent(boolean flood, long expectedAck, long timeoutMillis) implements Response {
    }

    /** RESP_CODE_CURR_TIME (9): the radio's clock, epoch seconds. */
    record CurrTime(long epochSeconds) implements Response {
    }

    /** RESP_CODE_NO_MORE_MESSAGES (10): the queue is empty. */
    record NoMoreMessages() implements Response {
    }

    /**
     * RESP_CODE_DEVICE_INFO (13), reply to DEVICE_QUERY (MyMesh.cpp:1045-1064). {@code repeat} and
     * {@code pathHashMode} are -1 when the firmware is too old to send them.
     */
    record DeviceInfo(int firmwareVersion, int maxContacts, int maxChannels, long blePin, String buildDate,
                      String model, String version, int repeat, int pathHashMode) implements Response {
    }

    /**
     * RESP_CODE_CONTACT_MSG_RECV_V3 (16): a direct message from a contact (queueMessage, MyMesh.cpp:428-466).
     * {@code route} is unknown when the message arrived direct.
     */
    record ContactMessage(byte[] fromPrefix, int snrQuarterDb, Route route, int textType, long timestamp,
                          String text) implements Response {
    }

    /** PUSH_CODE_ADVERT (0x80): an advert from a known contact was heard. */
    record Advert(byte[] publicKey) implements Response {
    }

    /** PUSH_CODE_PATH_UPDATED (0x81): a contact's path changed. */
    record PathUpdated(byte[] publicKey) implements Response {
    }

    /** PUSH_CODE_SEND_CONFIRMED (0x82): the ACK for a sent message arrived (MyMesh.cpp:404-425). */
    record SendConfirmed(long ack, long roundTripMillis) implements Response {
    }

    /** PUSH_CODE_MSG_WAITING (0x83): a message is waiting in the radio's queue. */
    record MessageWaiting() implements Response {
    }

    /** A frame this client does not use. */
    record Unknown(int code) implements Response {
    }
}
