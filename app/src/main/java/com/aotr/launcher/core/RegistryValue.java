package com.aotr.launcher.core;

/** One value in the Windows registry. Keys leave out HKEY_LOCAL_MACHINE and use Wine's spelling. */
public final class RegistryValue {
    public enum Type { TEXT, NUMBER, BINARY }

    public final String key;
    /** Null for a key's default value. */
    public final String name;
    public final Type type;
    /** The text itself, eight hex digits for a number, or pairs of hex digits for binary data. */
    public final String data;

    private RegistryValue(String key, String name, Type type, String data) {
        this.key = key;
        this.name = name;
        this.type = type;
        this.data = data;
    }

    public static RegistryValue text(String key, String name, String text) {
        return new RegistryValue(key, name, Type.TEXT, text);
    }

    public static RegistryValue number(String key, String name, int number) {
        return new RegistryValue(key, name, Type.NUMBER, String.format("%08x", number));
    }

    public static RegistryValue binary(String key, String name, String hexDigits) {
        return new RegistryValue(key, name, Type.BINARY, hexDigits);
    }

    public int asNumber() {
        return Integer.parseUnsignedInt(data, 16);
    }

    RegistryValue withText(String text) {
        return text(key, name, text);
    }

    RegistryValue withKey(String key) {
        return new RegistryValue(key, name, type, data);
    }

    @Override
    public String toString() {
        return key + " | " + name + " = " + type + " " + data;
    }
}
