package fr.levente.dxlight.sync;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import fr.levente.dxlight.color.Rgb;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Capture d'écran par DXGI Desktop Duplication (Windows 8+).
 * <p>
 * L'image reste sur la carte graphique : elle est copiée dans une texture à mipmaps, la carte génère
 * les niveaux réduits (chaque niveau moyenne les pixels du précédent), et seul un petit niveau
 * (~240 px de large) est rapatrié en mémoire. Quand l'écran ne change pas, Windows ne renvoie
 * aucune image et on réutilise les dernières couleurs.
 * <p>
 * Les interfaces COM sont appelées directement via leur table de méthodes (vtable). Les positions
 * viennent des en-têtes Windows (dxgi.h, dxgi1_2.h, d3d11.h). Le mode protégé de JNA transforme
 * un éventuel accès mémoire invalide en exception Java au lieu d'un plantage de la JVM.
 */
public final class DxgiScreenSampler implements ScreenSampler {

    private static final System.Logger LOG = System.getLogger(DxgiScreenSampler.class.getName());

    // ------------------------------------------------------------------ positions dans les vtables
    // IUnknown
    private static final int QUERY_INTERFACE = 0;
    private static final int RELEASE = 2;
    // IDXGIFactory1
    private static final int FACTORY1_ENUM_ADAPTERS1 = 12;
    // IDXGIAdapter
    private static final int ADAPTER_ENUM_OUTPUTS = 7;
    // IDXGIOutput / IDXGIOutput1
    private static final int OUTPUT_GET_DESC = 7;
    private static final int OUTPUT1_DUPLICATE_OUTPUT = 22;
    // IDXGIOutputDuplication
    private static final int DUPL_ACQUIRE_NEXT_FRAME = 8;
    private static final int DUPL_RELEASE_FRAME = 14;
    // ID3D11Device
    private static final int DEVICE_CREATE_TEXTURE_2D = 5;
    private static final int DEVICE_CREATE_SHADER_RESOURCE_VIEW = 7;
    // ID3D11Texture2D
    private static final int TEXTURE2D_GET_DESC = 10;
    // ID3D11DeviceContext
    private static final int CONTEXT_MAP = 14;
    private static final int CONTEXT_UNMAP = 15;
    private static final int CONTEXT_COPY_SUBRESOURCE_REGION = 46;
    private static final int CONTEXT_GENERATE_MIPS = 54;

    // ------------------------------------------------------------------ constantes Windows
    private static final String IID_IDXGI_FACTORY1 = "770aae78-f26f-4dba-a829-253c83d1b387";
    private static final String IID_IDXGI_OUTPUT1 = "00cddea8-939b-4b83-a340-a685226666cc";
    private static final String IID_ID3D11_TEXTURE2D = "6f15aaf2-d208-4e89-9ab4-489535d34f9c";

    private static final int S_OK = 0;
    private static final int DXGI_ERROR_NOT_FOUND = 0x887A0002;
    private static final int DXGI_ERROR_ACCESS_LOST = 0x887A0026;
    private static final int DXGI_ERROR_WAIT_TIMEOUT = 0x887A0027;
    private static final int D3D_DRIVER_TYPE_UNKNOWN = 0;
    private static final int D3D11_SDK_VERSION = 7;
    private static final int D3D11_CREATE_DEVICE_BGRA_SUPPORT = 0x20;
    private static final int DXGI_FORMAT_B8G8R8A8_UNORM = 87;
    private static final int D3D11_USAGE_DEFAULT = 0;
    private static final int D3D11_USAGE_STAGING = 3;
    private static final int D3D11_BIND_SHADER_RESOURCE = 0x8;
    private static final int D3D11_BIND_RENDER_TARGET = 0x20;
    private static final int D3D11_CPU_ACCESS_READ = 0x20000;
    private static final int D3D11_RESOURCE_MISC_GENERATE_MIPS = 0x1;
    private static final int D3D11_MAP_READ = 1;
    private static final int DXGI_MODE_ROTATION_UNSPECIFIED = 0;
    private static final int DXGI_MODE_ROTATION_IDENTITY = 1;

    /** Largeur maximale de la vignette lue sur le processeur. */
    private static final int MAX_THUMB_WIDTH = 256;
    /**
     * Pas d'attente : si l'écran n'a pas changé depuis le dernier passage, on garde les couleurs précédentes.
     * (Une attente bloquante faussait les mesures et retardait l'arrêt de la synchro.)
     */
    private static final int ACQUIRE_TIMEOUT_MS = 0;

    static {
        Native.setProtected(true);
    }

    // ------------------------------------------------------------------ état

    private final Rectangle physical;
    private Pointer adapter;
    private Pointer output1;
    private Pointer device;
    private Pointer context;
    private Pointer duplication;
    private Pointer mipTexture;
    private Pointer mipView;
    private Pointer staging;
    private int mipLevel;
    private int thumbWidth;
    private int thumbHeight;
    private int[] pixels;
    private List<Rgb> lastColors;

    public DxgiScreenSampler(int displayIndex) {
        this.physical = physicalBounds(displayIndex);
        try {
            openOutputAndDevice();
            createDuplication();
            createTextures();
        } catch (RuntimeException | Error e) {
            close();
            throw new IllegalStateException("Initialisation DXGI impossible : " + e.getMessage(), e);
        }
    }

    public Rectangle physicalBounds() {
        return new Rectangle(physical);
    }

    public String thumbnailSize() {
        return thumbWidth + "×" + thumbHeight + " (niveau de mipmap " + mipLevel + ")";
    }

    // ------------------------------------------------------------------ capture

    @Override
    public synchronized List<Rgb> sample(List<LedZone> zones) {
        try {
            if (duplication == null) {
                createDuplication();
            }
            if (acquireFrame()) {
                lastColors = averageZones(zones);
            }
            if (lastColors == null || lastColors.size() != zones.size()) {
                // Pas encore d'image (écran figé depuis le démarrage) : noir en attendant.
                lastColors = new ArrayList<>(java.util.Collections.nCopies(zones.size(), Rgb.BLACK));
            }
            return lastColors;
        } catch (Error e) {
            // Accès mémoire invalide intercepté par le mode protégé de JNA
            throw new IllegalStateException("Erreur native DXGI : " + e.getMessage(), e);
        }
    }

    /** @return vrai si une nouvelle image a été lue dans {@link #pixels} */
    private boolean acquireFrame() {
        Memory frameInfo = new Memory(64);
        PointerByReference resource = new PointerByReference();
        int hr = call(duplication, DUPL_ACQUIRE_NEXT_FRAME, ACQUIRE_TIMEOUT_MS, frameInfo, resource);
        if (hr == DXGI_ERROR_WAIT_TIMEOUT) {
            return false;
        }
        if (hr == DXGI_ERROR_ACCESS_LOST) {
            // Changement de mode, écran de verrouillage, UAC… : on recrée la duplication au prochain tour.
            LOG.log(System.Logger.Level.INFO, "Duplication DXGI perdue, elle sera recréée");
            release(duplication);
            duplication = null;
            return false;
        }
        check(hr, "AcquireNextFrame");
        Pointer frameResource = resource.getValue();
        Pointer frameTexture = null;
        try {
            int accumulated = frameInfo.getInt(16);
            long lastPresent = frameInfo.getLong(0);
            if (accumulated == 0 && lastPresent == 0) {
                return false; // seule la souris a bougé
            }
            frameTexture = queryInterface(frameResource, IID_ID3D11_TEXTURE2D);
            // Copie de l'image dans le niveau 0 de la texture à mipmaps, réduction par la carte graphique,
            // puis copie du petit niveau dans la texture lisible par le processeur.
            callVoid(context, CONTEXT_COPY_SUBRESOURCE_REGION, mipTexture, 0, 0, 0, 0, frameTexture, 0, null);
            callVoid(context, CONTEXT_GENERATE_MIPS, mipView);
            callVoid(context, CONTEXT_COPY_SUBRESOURCE_REGION, staging, 0, 0, 0, 0, mipTexture, mipLevel, null);
        } finally {
            release(frameTexture);
            release(frameResource);
            call(duplication, DUPL_RELEASE_FRAME);
        }
        readStaging();
        return true;
    }

    private void readStaging() {
        Memory mapped = new Memory(16); // D3D11_MAPPED_SUBRESOURCE : pData, RowPitch, DepthPitch
        check(call(context, CONTEXT_MAP, staging, 0, D3D11_MAP_READ, 0, mapped), "Map");
        try {
            Pointer data = mapped.getPointer(0);
            int rowPitch = mapped.getInt(Native.POINTER_SIZE);
            for (int y = 0; y < thumbHeight; y++) {
                data.read((long) y * rowPitch, pixels, y * thumbWidth, thumbWidth);
            }
        } finally {
            callVoid(context, CONTEXT_UNMAP, staging, 0);
        }
    }

    private List<Rgb> averageZones(List<LedZone> zones) {
        List<Rgb> colors = new ArrayList<>(zones.size());
        for (LedZone zone : zones) {
            int x0 = clamp((int) (zone.x0() * thumbWidth), thumbWidth - 1);
            int y0 = clamp((int) (zone.y0() * thumbHeight), thumbHeight - 1);
            int x1 = Math.max(x0 + 1, clamp((int) Math.ceil(zone.x1() * thumbWidth), thumbWidth));
            int y1 = Math.max(y0 + 1, clamp((int) Math.ceil(zone.y1() * thumbHeight), thumbHeight));
            long r = 0;
            long g = 0;
            long b = 0;
            for (int y = y0; y < y1; y++) {
                int row = y * thumbWidth;
                for (int x = x0; x < x1; x++) {
                    int p = pixels[row + x]; // octets B, G, R, A → entier 0xAARRGGBB
                    r += (p >> 16) & 0xFF;
                    g += (p >> 8) & 0xFF;
                    b += p & 0xFF;
                }
            }
            int count = (x1 - x0) * (y1 - y0);
            colors.add(new Rgb((int) (r / count), (int) (g / count), (int) (b / count)));
        }
        return colors;
    }

    // ------------------------------------------------------------------ initialisation

    /** Trouve la sortie (écran) DXGI qui correspond à l'écran demandé, et crée le device Direct3D associé. */
    private void openOutputAndDevice() {
        NativeLibrary dxgi = NativeLibrary.getInstance("dxgi");
        PointerByReference factoryRef = new PointerByReference();
        check(dxgi.getFunction("CreateDXGIFactory1").invokeInt(new Object[] {guid(IID_IDXGI_FACTORY1), factoryRef}),
                "CreateDXGIFactory1");
        Pointer factory = factoryRef.getValue();
        try {
            for (int a = 0; adapter == null; a++) {
                PointerByReference adapterRef = new PointerByReference();
                int hr = call(factory, FACTORY1_ENUM_ADAPTERS1, a, adapterRef);
                if (hr == DXGI_ERROR_NOT_FOUND) {
                    break;
                }
                check(hr, "EnumAdapters1");
                Pointer candidate = adapterRef.getValue();
                Pointer output = findOutput(candidate);
                if (output != null) {
                    adapter = candidate;
                    output1 = queryInterface(output, IID_IDXGI_OUTPUT1);
                    release(output);
                } else {
                    release(candidate);
                }
            }
        } finally {
            release(factory);
        }
        if (output1 == null) {
            throw new IllegalStateException("Aucune sortie DXGI ne correspond à l'écran " + physical);
        }

        NativeLibrary d3d11 = NativeLibrary.getInstance("d3d11");
        PointerByReference deviceRef = new PointerByReference();
        PointerByReference contextRef = new PointerByReference();
        check(d3d11.getFunction("D3D11CreateDevice").invokeInt(new Object[] {
                adapter, D3D_DRIVER_TYPE_UNKNOWN, null, D3D11_CREATE_DEVICE_BGRA_SUPPORT,
                null, 0, D3D11_SDK_VERSION, deviceRef, null, contextRef}), "D3D11CreateDevice");
        device = deviceRef.getValue();
        context = contextRef.getValue();
    }

    /** @return la sortie de cet adaptateur dont les coordonnées correspondent à l'écran, ou null */
    private Pointer findOutput(Pointer adapterPtr) {
        for (int o = 0; ; o++) {
            PointerByReference outputRef = new PointerByReference();
            int hr = call(adapterPtr, ADAPTER_ENUM_OUTPUTS, o, outputRef);
            if (hr == DXGI_ERROR_NOT_FOUND) {
                return null;
            }
            check(hr, "EnumOutputs");
            Pointer output = outputRef.getValue();
            // DXGI_OUTPUT_DESC : DeviceName WCHAR[32] (64 o), RECT (16 o), AttachedToDesktop, Rotation, HMONITOR
            Memory desc = new Memory(96);
            desc.clear();
            check(call(output, OUTPUT_GET_DESC, desc), "IDXGIOutput::GetDesc");
            int left = desc.getInt(64);
            int top = desc.getInt(68);
            int right = desc.getInt(72);
            int bottom = desc.getInt(76);
            int rotation = desc.getInt(84);
            LOG.log(System.Logger.Level.DEBUG, "Sortie DXGI {0},{1} → {2},{3} rotation {4}", left, top, right, bottom, rotation);
            if (left == physical.x && top == physical.y
                    && right - left == physical.width && bottom - top == physical.height) {
                if (rotation != DXGI_MODE_ROTATION_IDENTITY && rotation != DXGI_MODE_ROTATION_UNSPECIFIED) {
                    release(output);
                    throw new IllegalStateException("Écran pivoté non géré par la capture DXGI");
                }
                return output;
            }
            release(output);
        }
    }

    private void createDuplication() {
        PointerByReference duplRef = new PointerByReference();
        check(call(output1, OUTPUT1_DUPLICATE_OUTPUT, device, duplRef), "DuplicateOutput");
        duplication = duplRef.getValue();
    }

    /** Texture à mipmaps (taille écran) + texture lisible par le processeur (taille vignette). */
    private void createTextures() {
        int width = physical.width;
        int height = physical.height;
        mipLevel = 0;
        while ((width >> mipLevel) > MAX_THUMB_WIDTH) {
            mipLevel++;
        }
        thumbWidth = Math.max(1, width >> mipLevel);
        thumbHeight = Math.max(1, height >> mipLevel);
        pixels = new int[thumbWidth * thumbHeight];

        mipTexture = createTexture(width, height, mipLevel + 1, D3D11_USAGE_DEFAULT,
                D3D11_BIND_RENDER_TARGET | D3D11_BIND_SHADER_RESOURCE, 0, D3D11_RESOURCE_MISC_GENERATE_MIPS);
        PointerByReference viewRef = new PointerByReference();
        check(call(device, DEVICE_CREATE_SHADER_RESOURCE_VIEW, mipTexture, null, viewRef), "CreateShaderResourceView");
        mipView = viewRef.getValue();
        staging = createTexture(thumbWidth, thumbHeight, 1, D3D11_USAGE_STAGING, 0, D3D11_CPU_ACCESS_READ, 0);
        checkTextureSize(mipTexture, width, height);
    }

    private Pointer createTexture(int width, int height, int mipLevels, int usage, int bind, int cpu, int misc) {
        Memory desc = textureDesc(width, height, mipLevels, usage, bind, cpu, misc);
        PointerByReference ref = new PointerByReference();
        check(call(device, DEVICE_CREATE_TEXTURE_2D, desc, null, ref), "CreateTexture2D " + width + "×" + height);
        return ref.getValue();
    }

    /** D3D11_TEXTURE2D_DESC : 10 champs UINT dont SampleDesc {Count, Quality} = 11 entiers. */
    private static Memory textureDesc(int width, int height, int mipLevels, int usage, int bind, int cpu, int misc) {
        Memory d = new Memory(44);
        d.clear();
        d.setInt(0, width);
        d.setInt(4, height);
        d.setInt(8, mipLevels);
        d.setInt(12, 1);                        // ArraySize
        d.setInt(16, DXGI_FORMAT_B8G8R8A8_UNORM);
        d.setInt(20, 1);                        // SampleDesc.Count
        d.setInt(24, 0);                        // SampleDesc.Quality
        d.setInt(28, usage);
        d.setInt(32, bind);
        d.setInt(36, cpu);
        d.setInt(40, misc);
        return d;
    }

    /** Vérifie, en relisant la description, que la vtable visée est bien la bonne. */
    private static void checkTextureSize(Pointer texture, int width, int height) {
        Memory desc = new Memory(44);
        desc.clear();
        callVoid(texture, TEXTURE2D_GET_DESC, desc);
        if (desc.getInt(0) != width || desc.getInt(4) != height || desc.getInt(16) != DXGI_FORMAT_B8G8R8A8_UNORM) {
            throw new IllegalStateException("Description de texture incohérente");
        }
    }

    private static Rectangle physicalBounds(int displayIndex) {
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice screen = displayIndex == RobotScreenSampler.PRIMARY_DISPLAY
                ? env.getDefaultScreenDevice()
                : env.getScreenDevices()[displayIndex];
        Rectangle logical = screen.getDefaultConfiguration().getBounds();
        return new Rectangle(logical.x, logical.y,
                screen.getDisplayMode().getWidth(), screen.getDisplayMode().getHeight());
    }

    // ------------------------------------------------------------------ outils COM

    private static int call(Pointer object, int index, Object... args) {
        return function(object, index).invokeInt(withThis(object, args));
    }

    private static void callVoid(Pointer object, int index, Object... args) {
        function(object, index).invokeVoid(withThis(object, args));
    }

    private static Function function(Pointer object, int index) {
        Pointer vtable = object.getPointer(0);
        return Function.getFunction(vtable.getPointer((long) index * Native.POINTER_SIZE));
    }

    private static Object[] withThis(Pointer object, Object[] args) {
        Object[] all = new Object[args.length + 1];
        all[0] = object;
        System.arraycopy(args, 0, all, 1, args.length);
        return all;
    }

    private static Pointer queryInterface(Pointer object, String iid) {
        PointerByReference ref = new PointerByReference();
        check(call(object, QUERY_INTERFACE, guid(iid), ref), "QueryInterface " + iid);
        return ref.getValue();
    }

    private static void release(Pointer object) {
        if (object != null) {
            call(object, RELEASE);
        }
    }

    private static void releaseLogged(String name, Pointer object) {
        if (object != null) {
            LOG.log(System.Logger.Level.DEBUG, "Libération DXGI : {0}", name);
            release(object);
        }
    }

    private static void check(int hr, String what) {
        if (hr != S_OK) {
            throw new IllegalStateException(what + " a échoué (HRESULT 0x" + Integer.toHexString(hr).toUpperCase() + ")");
        }
    }

    /** GUID Windows : Data1 (4 o), Data2 (2 o), Data3 (2 o) en petit-boutiste, puis Data4 (8 o) tels quels. */
    static Memory guid(String text) {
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

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    @Override
    public synchronized void close() {
        try {
            releaseLogged("staging", staging);
            releaseLogged("vue mipmaps", mipView);
            releaseLogged("texture mipmaps", mipTexture);
            releaseLogged("duplication", duplication);
            releaseLogged("contexte", context);
            releaseLogged("device", device);
            releaseLogged("sortie", output1);
            releaseLogged("adaptateur", adapter);
            LOG.log(System.Logger.Level.INFO, "Capture DXGI libérée");
        } catch (RuntimeException | Error e) {
            LOG.log(System.Logger.Level.WARNING, "Libération DXGI incomplète : {0}", e.getMessage());
        } finally {
            staging = null;
            mipView = null;
            mipTexture = null;
            duplication = null;
            context = null;
            device = null;
            output1 = null;
            adapter = null;
        }
    }
}
