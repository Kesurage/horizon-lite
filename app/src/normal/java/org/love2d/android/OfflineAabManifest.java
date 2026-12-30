package org.love2d.android;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * Targeted AAPT2 protobuf XML rewrite for the standalone runtime manifest.
 * Schema: AOSP tools/aapt2/Resources.proto (XmlNode, XmlElement,
 * XmlAttribute, Item, String and Primitive). Other fields are retained verbatim.
 * No protobuf runtime is required on the device.
 */
final class OfflineAabManifest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String TEMPLATE = "com.example.codelove.offlinetemplate";
    private static final String RECEIVER = ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION";
    private static final String STARTUP = "androidx.startup.InitializationProvider";
    private static final int LIMIT = 4 * 1024 * 1024;

    private OfflineAabManifest() {}

    static byte[] rewrite(byte[] manifest, OfflineApkIdentity identity, int orientation,
                          int permissions, boolean customIcon, int renderer) throws IOException {
        if (identity == null || !OfflineBinaryManifest.validGameOptions(orientation, permissions)
                || !OfflineBinaryManifest.validRenderer(renderer)
                || identity.versionCode > 2100000000) throw new IOException("Invalid AAB identity or settings");
        Message root = Message.parse(manifest);
        Message element = root.message(1);
        if (!"manifest".equals(element.string(3))) throw new IOException("Missing manifest root");
        if (!TEMPLATE.equals(attributeValue(element, "", "package"))) throw new IOException("Unexpected template package");
        setString(element, "", "package", identity.packageName);
        setString(element, ANDROID, "versionName", identity.versionName);
        setInteger(element, "versionCode", identity.versionCode, Integer.toString(identity.versionCode));
        int seen = 0, applications = 0, declarations = 0, uses = 0, providers = 0, activities = 0, renderers = 0;
        for (Iterator<Field> it = element.fields.iterator(); it.hasNext();) {
            Field field = it.next();
            if (field.number != 5) continue;
            Message child = field.message();
            if (child.one(1) == null) continue; // text node
            Message xml = child.message(1);
            String tag = xml.string(3);
            if ("permission".equals(tag) || "uses-permission".equals(tag)
                    || "uses-permission-sdk-23".equals(tag)) {
                String name = attributeValue(xml, ANDROID, "name");
                if ((TEMPLATE + RECEIVER).equals(name)) {
                    setString(xml, ANDROID, "name", identity.packageName + RECEIVER);
                    if ("permission".equals(tag)) declarations++;
                    else uses++;
                } else if (!"permission".equals(tag)) {
                    int bit = permissionBit(name);
                    seen |= bit;
                    if (bit != 0 && (permissions & bit) == 0) {
                        it.remove();
                        continue;
                    }
                }
            } else if ("application".equals(tag)) {
                applications++;
                setString(xml, ANDROID, "label", identity.displayName);
                if (!customIcon) {
                    removeAttribute(xml, "icon");
                    removeAttribute(xml, "roundIcon");
                }
                for (Field sub : xml.fields) {
                    if (sub.number != 5) continue;
                    Message node = sub.message();
                    if (node.one(1) == null) continue;
                    Message component = node.message(1);
                    String type = component.string(3);
                    String name = attributeValue(component, ANDROID, "name");
                    if ("activity".equals(type) && "org.love2d.android.GameActivity".equals(name)) {
                        activities++;
                        setInteger(component, "screenOrientation", orientation,
                            orientation == OfflineBinaryManifest.HORIZONTAL ? "sensorLandscape"
                            : orientation == OfflineBinaryManifest.VERTICAL ? "sensorPortrait" : "unspecified");
                    } else if ("meta-data".equals(type)
                            && OfflineBinaryManifest.RENDERER_METADATA.equals(name)) {
                        renderers++;
                        Field value = attribute(component, ANDROID, "value");
                        if (value == null) throw new IOException("Missing export renderer metadata");
                        Message primitive = value.message().message(6).message(7);
                        long previous = primitive.number(6);
                        if (primitive.one(6) == null || previous != (int) previous
                                || !OfflineBinaryManifest.validRenderer((int) previous))
                            throw new IOException("Invalid export renderer metadata");
                        setInteger(component, "value", renderer, Integer.toString(renderer));
                    } else if ("provider".equals(type) && STARTUP.equals(name)) {
                        providers++;
                        if (!(TEMPLATE + ".androidx-startup").equals(attributeValue(component, ANDROID, "authorities")))
                            throw new IOException("Unexpected AndroidX Startup authority");
                        setString(component, ANDROID, "authorities", identity.packageName + ".androidx-startup");
                    }
                    node.setBytes(1, component.bytes());
                    sub.replace(node.bytes());
                }
            }
            child.setBytes(1, xml.bytes());
            field.replace(child.bytes());
        }
        if (applications != 1 || activities != 1 || declarations != 1 || uses != 1
                || providers != 1 || renderers != 1 || (seen & permissions) != permissions)
            throw new IOException("Incomplete AAB template manifest");
        root.setBytes(1, element.bytes());
        return root.bytes();
    }

    private static int permissionBit(String name) {
        if ("android.permission.INTERNET".equals(name)) return OfflineBinaryManifest.INTERNET;
        if ("android.permission.VIBRATE".equals(name)) return OfflineBinaryManifest.VIBRATE;
        if ("android.permission.BLUETOOTH".equals(name) || "android.permission.BLUETOOTH_ADMIN".equals(name)
                || "android.permission.BLUETOOTH_CONNECT".equals(name) || "android.permission.BLUETOOTH_SCAN".equals(name)
                || "android.permission.BLUETOOTH_ADVERTISE".equals(name)) return OfflineBinaryManifest.BLUETOOTH;
        if ("android.permission.RECORD_AUDIO".equals(name)) return OfflineBinaryManifest.MICROPHONE;
        return 0;
    }

    private static Field attribute(Message element, String ns, String name) throws IOException {
        Field found = null;
        for (Field field : element.fields) {
            if (field.number != 4) continue;
            Message attr = field.message();
            if (ns.equals(attr.string(1)) && name.equals(attr.string(2))) {
                if (found != null) throw new IOException("Duplicate manifest attribute: " + name);
                found = field;
            }
        }
        return found;
    }

    private static String attributeValue(Message element, String ns, String name) throws IOException {
        Field field = attribute(element, ns, name);
        if (field == null) return "";
        Message attr = field.message();
        Field compiled = attr.one(6);
        if (compiled != null) {
            Message item = compiled.message();
            Field value = item.one(2);
            if (value == null) value = item.one(3);
            if (value != null) return value.message().string(1);
        }
        return attr.string(3);
    }

    private static void setString(Message element, String ns, String name, String value) throws IOException {
        Field field = attribute(element, ns, name);
        if (field == null) throw new IOException("Missing manifest attribute: " + name);
        Message attr = field.message();
        attr.setString(3, value);
        // The package attribute has no Android resource ID; retain its raw form
        // if the compiler did not provide a compiled item.
        if (attr.one(6) != null || !ns.isEmpty()) {
            Message string = new Message();
            string.setString(1, value);
            Message item = new Message();
            item.setBytes(2, string.bytes());
            attr.setBytes(6, item.bytes());
        }
        field.replace(attr.bytes());
    }

    private static void setInteger(Message element, String name, int value, String raw) throws IOException {
        Field field = attribute(element, ANDROID, name);
        if (field == null) throw new IOException("Missing manifest attribute: " + name);
        Message attr = field.message();
        attr.setString(3, raw);
        Message primitive = new Message();
        primitive.fields.add(new Field(6, 0, varint(value)));
        Message item = new Message();
        item.setBytes(7, primitive.bytes());
        attr.setBytes(6, item.bytes());
        field.replace(attr.bytes());
    }

    private static void removeAttribute(Message element, String name) throws IOException {
        Field field = attribute(element, ANDROID, name);
        if (field != null) element.fields.remove(field);
    }

    // Small bounded wire reader: parses only fields in the edited messages;
    // preserves the opaque payloads of unrelated length-delimited fields.
    static final class Message {
        final List<Field> fields = new ArrayList<>();
        static Message parse(byte[] bytes) throws IOException {
            if (bytes.length > LIMIT) throw new IOException("Oversized protobuf manifest");
            Message m = new Message();
            int[] pos = {0};
            while (pos[0] < bytes.length) {
                long tag = readVarint(bytes, pos);
                int wire = (int)(tag & 7);
                long number = tag >>> 3;
                if (number < 1 || number > 0x1fffffffL || m.fields.size() >= 20000)
                    throw new IOException("Invalid protobuf field");
                int start = pos[0], length;
                if (wire == 0) {
                    readVarint(bytes, pos);
                    length = pos[0] - start;
                } else {
                    if (wire == 2) {
                        long n = readVarint(bytes, pos);
                        if (n < 0 || n > bytes.length - pos[0]) throw new IOException("Invalid protobuf length");
                        length = (int)n;
                        start = pos[0];
                    } else if (wire == 1) length = 8;
                    else if (wire == 5) length = 4;
                    else throw new IOException("Unsupported protobuf wire type");
                    if (length > bytes.length - pos[0]) throw new IOException("Truncated protobuf field");
                    pos[0] += length;
                }
                m.fields.add(new Field((int)number, wire, Arrays.copyOfRange(bytes, start, start + length)));
            }
            return m;
        }
        Field one(int number) throws IOException {
            Field result = null;
            for (Field field : fields) if (field.number == number) {
                if (result != null) throw new IOException("Duplicate protobuf field");
                result = field;
            }
            return result;
        }
        Message message(int number) throws IOException {
            Field field = one(number);
            if (field == null) throw new IOException("Missing protobuf message");
            return field.message();
        }
        String string(int number) throws IOException {
            Field field = one(number);
            if (field == null) return "";
            if (field.wire != 2) throw new IOException("Invalid protobuf string");
            return new String(field.data, StandardCharsets.UTF_8);
        }
        long number(int number) throws IOException {
            Field field = one(number);
            if (field == null) return 0;
            if (field.wire != 0) throw new IOException("Invalid protobuf number");
            return readVarint(field.data, new int[]{0});
        }
        void setString(int number, String text) throws IOException {
            setBytes(number, text.getBytes(StandardCharsets.UTF_8));
        }
        void setBytes(int number, byte[] bytes) throws IOException {
            Field field = one(number);
            if (field == null) fields.add(new Field(number, 2, bytes));
            else field.replace(bytes);
        }
        byte[] bytes() throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (Field field : fields) {
                write(out, varint(((long)field.number << 3) | field.wire));
                if (field.wire == 2) write(out, varint(field.data.length));
                write(out, field.data);
                if (out.size() > LIMIT) throw new IOException("Oversized protobuf manifest");
            }
            return out.toByteArray();
        }
    }

    static final class Field {
        final int number, wire;
        byte[] data;
        Field(int number, int wire, byte[] data) { this.number = number; this.wire = wire; this.data = data; }
        Message message() throws IOException {
            if (wire != 2) throw new IOException("Invalid protobuf message");
            return Message.parse(data);
        }
        void replace(byte[] bytes) throws IOException {
            if (wire != 2) throw new IOException("Invalid protobuf replacement");
            data = bytes;
        }
    }

    private static long readVarint(byte[] bytes, int[] pos) throws IOException {
        long result = 0;
        for (int shift = 0; shift <= 63; shift += 7) {
            if (pos[0] >= bytes.length) throw new IOException("Truncated protobuf varint");
            int b = bytes[pos[0]++] & 255;
            if (shift == 63 && b > 1) throw new IOException("Overflowing protobuf varint");
            result |= (long)(b & 127) << shift;
            if ((b & 128) == 0) return result;
        }
        throw new IOException("Invalid protobuf varint");
    }

    private static byte[] varint(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(10);
        while ((value & ~127L) != 0) {
            out.write((int)value & 127 | 128);
            value >>>= 7;
        }
        out.write((int)value);
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, byte[] bytes) {
        out.write(bytes, 0, bytes.length);
    }
}
