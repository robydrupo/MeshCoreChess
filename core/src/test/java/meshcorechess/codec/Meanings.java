package meshcorechess.codec;

import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import meshcorechess.companion.Command;
import meshcorechess.companion.Response;
import meshcorechess.companion.Route;

/**
 * Test adapter between the codec's types and the codec tables' {@code meaning} vocabulary (see the header of
 * {@code specs/codec/frames.md}). Only this class knows both.
 */
final class Meanings {

    /** ADV_TYPE_* names, by value (src/helpers/AdvertDataHelpers.h:7-11). */
    private static final List<String> ADV_TYPES = List.of("none", "chat", "repeater", "room", "sensor");
    /** TXT_TYPE_* names, by value (src/helpers/TxtDataHelpers.h:6-9). */
    private static final List<String> TEXT_TYPES = List.of("plain", "cli_data", "signed_plain", "cli_command");

    private Meanings() {
    }

    /** The table meaning of a decoded frame. */
    static String of(Response r) {
        if (r instanceof Response.Ok o) {
            return "ok";
        }
        if (r instanceof Response.Error e) {
            return join("error", "code=" + e.code());
        }
        if (r instanceof Response.ContactsStart c) {
            return join("contacts_start", "total=" + c.total());
        }
        if (r instanceof Response.ContactInfo c) {
            return join("contact", "name=\"" + c.name() + "\"",
                    "type=" + ADV_TYPES.get(c.type()), "key=" + hex(c.publicKey()), "flags=" + c.flags(),
                    "path=" + contactPath(c.route()), "route=" + (c.route().byteLength() == 0 ? "-" : hex(c.route().ids())),
                    "last_advert=" + c.lastAdvert(), "lat=" + degrees(c.latMicro()), "lon=" + degrees(c.lonMicro()),
                    "lastmod=" + c.lastmod());
        }
        if (r instanceof Response.EndOfContacts e) {
            return join("end_of_contacts", "lastmod=" + e.lastmod());
        }
        if (r instanceof Response.SelfInfo s) {
            return join("self_info", "name=\"" + s.name() + "\"",
                    "type=" + ADV_TYPES.get(s.type()), "key=" + hex(s.publicKey()), "tx_power=" + s.txPower(),
                    "max_tx_power=" + s.maxTxPower(), "lat=" + degrees(s.latMicro()), "lon=" + degrees(s.lonMicro()),
                    "multi_acks=" + s.multiAcks(), "advert_loc_policy=" + s.advertLocPolicy(),
                    String.format(Locale.ROOT, "telemetry=0x%02x", s.telemetry()), "manual_add=" + s.manualAdd(),
                    "freq_khz=" + s.freqKhz(), "bw_hz=" + s.bwHz(), "sf=" + s.sf(), "cr=" + s.cr());
        }
        if (r instanceof Response.Sent s) {
            return join("sent", "route=" + (s.flood() ? "flood" : "direct"), "ack=" + ack(s.expectedAck()),
                    "timeout_ms=" + s.timeoutMillis());
        }
        if (r instanceof Response.CurrTime t) {
            return join("curr_time", "time=" + t.epochSeconds());
        }
        if (r instanceof Response.NoMoreMessages n) {
            return "no_more_messages";
        }
        if (r instanceof Response.DeviceInfo d) {
            return join("device_info", "firmware=" + d.firmwareVersion(),
                    "max_contacts=" + d.maxContacts(), "max_channels=" + d.maxChannels(), "ble_pin=" + d.blePin(),
                    "build=\"" + d.buildDate() + "\"", "model=\"" + d.model() + "\"", "version=\"" + d.version() + "\"",
                    "repeat=" + d.repeat(), "path_hash_mode=" + d.pathHashMode());
        }
        if (r instanceof Response.ContactMessage m) {
            return join("contact_message_v3", "from=" + hex(m.fromPrefix()),
                    "snr=" + snr(m.snrQuarterDb()), "path=" + (m.route().known() ? contactPath(m.route()) : "direct"),
                    "type=" + TEXT_TYPES.get(m.textType()), "timestamp=" + m.timestamp(), "\"" + m.text() + "\"");
        }
        if (r instanceof Response.Advert a) {
            return join("advert", "key=" + hex(a.publicKey()));
        }
        if (r instanceof Response.PathUpdated p) {
            return join("path_updated", "key=" + hex(p.publicKey()));
        }
        if (r instanceof Response.SendConfirmed c) {
            return join("send_confirmed", "ack=" + ack(c.ack()),
                    "round_trip_ms=" + c.roundTripMillis());
        }
        if (r instanceof Response.MessageWaiting w) {
            return "message_waiting";
        }
        if (r instanceof Response.Unknown u) {
            return join("unknown", "code=" + u.code());
        }
        throw new IllegalArgumentException("no meaning for " + r);
    }

    /** The command described by a table meaning. */
    static Command command(String name, Map<String, String> f, String text) {
        return switch (name) {
            case "app_start" -> new Command.AppStart(f.get("app"));
            case "device_query" -> new Command.DeviceQuery(Integer.parseInt(f.get("app_version")));
            case "get_contacts" -> new Command.GetContacts();
            case "get_device_time" -> new Command.GetDeviceTime();
            case "sync_next_message" -> new Command.SyncNextMessage();
            case "reset_path" -> new Command.ResetPath(HexFormat.of().parseHex(f.get("key")));
            case "send_text" -> new Command.SendText(HexFormat.of().parseHex(f.get("to")),
                    TEXT_TYPES.indexOf(f.get("type")), Integer.parseInt(f.get("attempt")),
                    Long.parseLong(f.get("timestamp")), text);
            default -> throw new IllegalArgumentException("not a command of this client: " + name);
        };
    }

    private static String contactPath(Route r) {
        return r.known() ? r.hops() + " hops, " + r.idSize() + "-byte hash" : "unknown";
    }

    private static String degrees(int micro) {
        return String.format(Locale.ROOT, "%.6f", micro / 1_000_000.0);
    }

    /** SNR in dB from quarter-dB steps: one decimal, or two for .25 and .75 (e.g. 6.25, -3.5, 4.0). */
    private static String snr(int quarters) {
        return String.format(Locale.ROOT, quarters % 2 != 0 ? "%.2f" : "%.1f", quarters / 4.0);
    }

    private static String ack(long ack) {
        return String.format(Locale.ROOT, "0x%08x", ack);
    }

    private static String hex(byte[] b) {
        return HexFormat.of().formatHex(b);
    }

    private static String join(String name, String... fields) {
        return name + "  " + String.join("  ", fields);
    }
}
