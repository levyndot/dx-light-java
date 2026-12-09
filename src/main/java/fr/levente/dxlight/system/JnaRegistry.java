package fr.levente.dxlight.system;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;

import java.util.Optional;

/**
 * {@link Registry} branché sur advapi32.dll via JNA (sans jna-platform).
 */
final class JnaRegistry implements Registry {

    /** HKEY_CURRENT_USER = (HKEY)(ULONG_PTR)(LONG)0x80000001 : valeur signée, étendue sur 64 bits. */
    private static final Pointer HKEY_CURRENT_USER = new Pointer(0xFFFF_FFFF_8000_0001L);
    private static final int KEY_QUERY_VALUE = 0x0001;
    private static final int KEY_SET_VALUE = 0x0002;
    private static final int REG_SZ = 1;
    private static final int REG_BINARY = 3;
    private static final int ERROR_SUCCESS = 0;
    private static final int ERROR_FILE_NOT_FOUND = 2;

    /** Fonctions du registre utilisées (versions Unicode). */
    interface Advapi32 extends Library {
        int RegOpenKeyExW(Pointer key, WString subKey, int options, int access, PointerByReference result);

        int RegQueryValueExW(Pointer key, WString name, Pointer reserved, IntByReference type, Pointer data,
                             IntByReference size);

        int RegDeleteValueW(Pointer key, WString name);

        int RegCloseKey(Pointer key);
    }

    private final Advapi32 advapi;

    JnaRegistry() {
        this.advapi = Native.load("advapi32", Advapi32.class);
    }

    @Override
    public Optional<String> readString(String key, String name) {
        return read(key, name, REG_SZ, (data, size) -> data.getWideString(0));
    }

    @Override
    public Optional<byte[]> readBinary(String key, String name) {
        return read(key, name, REG_BINARY, (data, size) -> data.getByteArray(0, size));
    }

    @Override
    public void deleteValue(String key, String name) {
        PointerByReference handle = new PointerByReference();
        int rc = advapi.RegOpenKeyExW(HKEY_CURRENT_USER, new WString(key), 0, KEY_SET_VALUE, handle);
        if (rc == ERROR_FILE_NOT_FOUND) {
            return;
        }
        check(rc, "ouverture de " + key);
        try {
            rc = advapi.RegDeleteValueW(handle.getValue(), new WString(name));
            if (rc != ERROR_FILE_NOT_FOUND) {
                check(rc, "suppression de " + name);
            }
        } finally {
            advapi.RegCloseKey(handle.getValue());
        }
    }

    private interface Decoder<T> {
        T decode(Memory data, int size);
    }

    private <T> Optional<T> read(String key, String name, int expectedType, Decoder<T> decoder) {
        PointerByReference handle = new PointerByReference();
        int rc = advapi.RegOpenKeyExW(HKEY_CURRENT_USER, new WString(key), 0, KEY_QUERY_VALUE, handle);
        if (rc == ERROR_FILE_NOT_FOUND) {
            return Optional.empty();
        }
        check(rc, "ouverture de " + key);
        try {
            IntByReference type = new IntByReference();
            IntByReference size = new IntByReference();
            rc = advapi.RegQueryValueExW(handle.getValue(), new WString(name), null, type, null, size);
            if (rc == ERROR_FILE_NOT_FOUND || type.getValue() != expectedType) {
                return Optional.empty();
            }
            check(rc, "lecture de " + name);
            // +2 octets : garantit un zéro terminal même si la valeur a été écrite sans.
            Memory data = new Memory(size.getValue() + 2L);
            data.clear();
            check(advapi.RegQueryValueExW(handle.getValue(), new WString(name), null, type, data, size),
                    "lecture de " + name);
            return Optional.of(decoder.decode(data, size.getValue()));
        } finally {
            advapi.RegCloseKey(handle.getValue());
        }
    }

    private static void check(int rc, String what) {
        if (rc != ERROR_SUCCESS) {
            throw new IllegalStateException("Registre Windows : échec de " + what + " (code " + rc + ")");
        }
    }
}
