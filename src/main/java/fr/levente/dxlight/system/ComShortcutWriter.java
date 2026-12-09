package fr.levente.dxlight.system;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/**
 * {@link ShortcutWriter} par l'objet COM ShellLink de Windows (IShellLinkW + IPersistFile), appelé via JNA.
 * <p>
 * Les objets du Shell veulent un thread COM « appartement » : chaque écriture se fait donc dans un thread dédié,
 * initialisé puis libéré, quel que soit le thread appelant (HTTP, menu de l'icône…).
 */
final class ComShortcutWriter implements ShortcutWriter {

    private static final String CLSID_SHELL_LINK = "00021401-0000-0000-C000-000000000046";
    private static final String IID_ISHELL_LINK_W = "000214F9-0000-0000-C000-000000000046";
    private static final String IID_IPERSIST_FILE = "0000010B-0000-0000-C000-000000000046";

    private static final int COINIT_APARTMENTTHREADED = 0x2;
    private static final int CLSCTX_INPROC_SERVER = 0x1;
    private static final int S_OK = 0;
    private static final int S_FALSE = 1;

    // Positions dans les vtables (IUnknown occupe 0 à 2).
    private static final int QUERY_INTERFACE = 0;
    private static final int RELEASE = 2;
    private static final int SHELL_LINK_SET_DESCRIPTION = 7;
    private static final int SHELL_LINK_SET_WORKING_DIRECTORY = 9;
    private static final int SHELL_LINK_SET_ARGUMENTS = 11;
    private static final int SHELL_LINK_SET_ICON_LOCATION = 17;
    private static final int SHELL_LINK_SET_PATH = 20;
    private static final int PERSIST_FILE_SAVE = 6;

    @Override
    public void write(Path shortcut, LaunchCommand launch, String description, Path iconPath) {
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        Thread worker = Thread.ofPlatform().name("dxlight-raccourci").start(() -> {
            try {
                writeInComApartment(shortcut, launch, description, iconPath);
            } catch (RuntimeException e) {
                failure.set(e);
            }
        });
        try {
            worker.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Création du raccourci interrompue", e);
        }
        if (failure.get() != null) {
            throw failure.get();
        }
    }

    private static void writeInComApartment(Path shortcut, LaunchCommand launch, String description, Path iconPath) {
        try {
            Files.createDirectories(shortcut.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        NativeLibrary ole32 = NativeLibrary.getInstance("ole32");
        int init = ole32.getFunction("CoInitializeEx").invokeInt(new Object[] {null, COINIT_APARTMENTTHREADED});
        try {
            PointerByReference ref = new PointerByReference();
            check(ole32.getFunction("CoCreateInstance").invokeInt(new Object[] {
                    guid(CLSID_SHELL_LINK), null, CLSCTX_INPROC_SERVER, guid(IID_ISHELL_LINK_W), ref}), "CoCreateInstance");
            Pointer link = ref.getValue();
            try {
                check(call(link, SHELL_LINK_SET_PATH, new WString(launch.target())), "SetPath");
                check(call(link, SHELL_LINK_SET_ARGUMENTS, new WString(launch.arguments())), "SetArguments");
                check(call(link, SHELL_LINK_SET_WORKING_DIRECTORY, new WString(launch.workingDirectory())),
                        "SetWorkingDirectory");
                check(call(link, SHELL_LINK_SET_DESCRIPTION, new WString(description)), "SetDescription");
                if (iconPath != null) {
                    check(call(link, SHELL_LINK_SET_ICON_LOCATION, new WString(iconPath.toString()), 0), "SetIconLocation");
                }
                PointerByReference fileRef = new PointerByReference();
                check(call(link, QUERY_INTERFACE, guid(IID_IPERSIST_FILE), fileRef), "QueryInterface IPersistFile");
                Pointer file = fileRef.getValue();
                try {
                    check(call(file, PERSIST_FILE_SAVE, new WString(shortcut.toString()), 1), "Save");
                } finally {
                    call(file, RELEASE);
                }
            } finally {
                call(link, RELEASE);
            }
        } finally {
            if (init == S_OK || init == S_FALSE) {
                ole32.getFunction("CoUninitialize").invokeVoid(new Object[0]);
            }
        }
    }

    private static int call(Pointer object, int index, Object... args) {
        Pointer vtable = object.getPointer(0);
        Function function = Function.getFunction(vtable.getPointer((long) index * Native.POINTER_SIZE));
        Object[] all = new Object[args.length + 1];
        all[0] = object;
        System.arraycopy(args, 0, all, 1, args.length);
        return function.invokeInt(all);
    }

    private static void check(int hr, String what) {
        if (hr != S_OK) {
            throw new IllegalStateException("Raccourci Windows : échec de " + what
                    + " (HRESULT 0x" + Integer.toHexString(hr).toUpperCase() + ")");
        }
    }

    /** GUID Windows : Data1 (4 o), Data2 (2 o), Data3 (2 o) en petit-boutiste, puis Data4 (8 o) tels quels. */
    private static Memory guid(String text) {
        String hex = text.replace("-", "");
        Memory m = new Memory(16);
        m.setInt(0, (int) Long.parseLong(hex.substring(0, 8), 16));
        m.setShort(4, (short) Integer.parseInt(hex.substring(8, 12), 16));
        m.setShort(6, (short) Integer.parseInt(hex.substring(12, 16), 16));
        for (int i = 0; i < 8; i++) {
            m.setByte(8 + i, (byte) Integer.parseInt(hex.substring(16 + i * 2, 18 + i * 2), 16));
        }
        return m;
    }
}
