package mchorse.bbs_mod.graphics.window;

import com.mojang.logging.LogUtils;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.importers.ImporterUtils;
import mchorse.bbs_mod.ui.framework.elements.input.UINumericInput;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWNativeX11;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.Callback;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;
import org.lwjgl.system.linux.X11;
import org.lwjgl.system.linux.XErrorEvent;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class Window
{
    private static final int X11_ERROR_LOG_LIMIT = 8;
    private static final long WAYLAND_CLIPBOARD_TIMEOUT_MS = 300L;

    private static final Logger LOGGER = LogUtils.getLogger();

    private static int verticalScroll;
    private static long lastScroll;
    private static final Map<Integer, Long> standardCursors = new HashMap<>();
    private static int currentCursorShape = -1;
    private static Callback x11ErrorHandler;
    private static long previousX11ErrorHandler;
    private static int x11ErrorLogCount;
    private static boolean x11ErrorHandlerInstalled;

    private static final GLFWErrorCallback clipboardErrorPrint = GLFWErrorCallback.createPrint(System.err);
    private static final GLFWErrorCallback clipboardErrorCallback = GLFWErrorCallback.create((error, description) ->
    {
        if (error != GLFW.GLFW_FORMAT_UNAVAILABLE)
        {
            clipboardErrorPrint.invoke(error, description);
        }
    });

    public static long getWindow()
    {
        return MinecraftClient.getInstance().getWindow().getHandle();
    }

    public static void setVerticalScroll(int scroll)
    {
        verticalScroll = scroll;
        lastScroll = System.currentTimeMillis();
    }

    public static int getVerticalScroll()
    {
        if (lastScroll + 5 < System.currentTimeMillis())
        {
            return 0;
        }

        return verticalScroll;
    }

    public static boolean isMouseButtonPressed(int mouse)
    {
        return GLFW.glfwGetMouseButton(getWindow(), mouse) == GLFW.GLFW_PRESS;
    }

    public static boolean isCtrlPressed()
    {
        return Screen.hasControlDown();
    }

    public static boolean isShiftPressed()
    {
        return Screen.hasShiftDown();
    }

    public static boolean isAltPressed()
    {
        return Screen.hasAltDown();
    }

    public static boolean isKeyPressed(int key)
    {
        return InputUtil.isKeyPressed(getWindow(), key);
    }

    public static String getClipboard()
    {
        GLFWErrorCallback previous = GLFW.glfwSetErrorCallback(clipboardErrorCallback);

        try
        {
            String string = GLFW.glfwGetClipboardString(getWindow());

            return string == null ? "" : string;
        }
        catch (Exception e)
        {}
        finally
        {
            GLFW.glfwSetErrorCallback(previous);
        }

        return "";
    }


    /**
     * Read copied file paths or {@code file://} URIs from the system clipboard,
     * falling back to {@code wl-paste} on Wayland when GLFW only sees plain text.
     */
    public static List<File> getClipboardFiles()
    {
        List<File> files = ImporterUtils.parseClipboardFiles(getClipboard());

        if (!files.isEmpty() || !isWayland())
        {
            return files;
        }

        files = ImporterUtils.parseClipboardFiles(readWaylandClipboard("text/uri-list"));

        if (!files.isEmpty())
        {
            return files;
        }

        return ImporterUtils.parseClipboardFiles(readWaylandClipboard("x-special/gnome-copied-files"));
    }


    private static String readWaylandClipboard(String mimeType)
    {
        Process process = null;

        try
        {
            ProcessBuilder builder = new ProcessBuilder("wl-paste", "--no-newline", "--type", mimeType);

            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            process = builder.start();

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            InputStream stream = process.getInputStream();
            Thread reader = new Thread(() ->
            {
                byte[] buffer = new byte[4096];

                try
                {
                    int read;

                    while ((read = stream.read(buffer)) != -1)
                    {
                        output.write(buffer, 0, read);
                    }
                }
                catch (Exception ignored)
                {}
            }, "BBS Wayland clipboard");

            reader.setDaemon(true);
            reader.start();

            if (!process.waitFor(WAYLAND_CLIPBOARD_TIMEOUT_MS, TimeUnit.MILLISECONDS))
            {
                process.destroyForcibly();

                return "";
            }

            reader.join(WAYLAND_CLIPBOARD_TIMEOUT_MS);

            if (process.exitValue() == 0)
            {
                return output.toString(StandardCharsets.UTF_8);
            }
        }
        catch (Exception ignored)
        {
            if (process != null)
            {
                process.destroyForcibly();
            }
        }

        return "";
    }

    public static MapType getClipboardMap()
    {
        return DataToString.mapFromString(getClipboard());
    }

    /**
     * Get a data map from clipboard with verification key.
     */
    public static MapType getClipboardMap(String verificationKey)
    {
        MapType data = DataToString.mapFromString(getClipboard());

        return data != null && data.getBool(verificationKey) ? data : null;
    }

    public static ListType getClipboardList()
    {
        return DataToString.listFromString(getClipboard());
    }

    public static void setClipboard(String string)
    {
        if (string.length() > 1024)
        {
            byte[] bytes = string.getBytes(StandardCharsets.UTF_8);
            ByteBuffer buffer = MemoryUtil.memAlloc(bytes.length + 1);

            buffer.put(bytes);
            buffer.put((byte) 0);
            buffer.flip();

            GLFW.glfwSetClipboardString(getWindow(), buffer);

            MemoryUtil.memFree(buffer);
        }
        else
        {
            GLFW.glfwSetClipboardString(getWindow(), string);
        }
    }

    public static void setClipboard(BaseType data)
    {
        if (data != null)
        {
            setClipboard(DataToString.toString(data, true));
        }
    }

    /**
     * Save given data to clipboard with a verification key that could be
     * used in {@link #getClipboardMap(String)} to decode data.
     */
    public static void setClipboard(MapType data, String verificationKey)
    {
        if (data != null)
        {
            data.putBool(verificationKey, true);
        }

        setClipboard(data);
    }

    public static void moveCursor(int x, int y)
    {
        if (isWayland())
        {
            return;
        }

        long handle = getWindow();

        GLFW.glfwSetCursorPos(handle, x, y);

        try
        {
            if (GLFW.glfwGetInputMode(handle, GLFW.GLFW_CURSOR) == GLFW.GLFW_CURSOR_DISABLED)
            {
                MinecraftClient mc = MinecraftClient.getInstance();

                if (mc != null && mc.mouse != null)
                {
                    mc.mouse.x = x;
                    mc.mouse.y = y;
                }
            }
        }
        catch (Throwable ignored)
        {}
    }

    /**
     * Who is holding the pointer hidden. The mouse is an input rather than a cursor for more
     * than one thing - a driven actor, the flight camera's free look - and they can want it at
     * the same time, so each asks by its own key and the pointer only comes back once the last
     * of them has let go.
     */
    private static final Set<Object> cursorHolders = new HashSet<>();

    /**
     * Hide or show the pointer on behalf of the given holder. Hidden is how the game itself
     * holds the mouse: no cursor drawn, and the travel isn't stopped by the edge of the screen.
     *
     * <p>Safe to call every frame, and worth calling every frame while it's needed: the mode
     * only reaches GLFW when it actually differs, and Minecraft shows the pointer again
     * whenever a screen opens, so a holder that outlives that puts it back on the next frame.</p>
     */
    public static void setCursorHidden(Object holder, boolean hidden)
    {
        if (hidden)
        {
            cursorHolders.add(holder);
        }
        else
        {
            cursorHolders.remove(holder);
        }

        boolean hide = !cursorHolders.isEmpty();

        /* Without a screen up the pointer is Minecraft's, hidden for the game - showing it
         * again is only ever this code's business over a screen. */
        if (!hide && MinecraftClient.getInstance().currentScreen == null)
        {
            return;
        }

        long window = getWindow();
        int mode = hide ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL;

        if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) != mode)
        {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, mode);
        }
    }


    public static boolean isWindows()
    {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }


    public static boolean isLinuxLike()
    {
        String os = System.getProperty("os.name", "").toLowerCase();

        return os.contains("nux") || os.contains("nix") || os.contains("aix");
    }


    public static boolean isWayland()
    {
        if (!isLinuxLike())
        {
            return false;
        }

        try
        {
            return GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WAYLAND;
        }
        catch (Throwable ignored)
        {
            return false;
        }
    }


    public static boolean updateCursorHold(Object holder, boolean currentlyHolding, boolean shouldHold)
    {
        if (isWindows())
        {
            return false;
        }

        try
        {
            if (shouldHold)
            {
                setCursorHidden(holder, true);

                return true;
            }
            else if (currentlyHolding)
            {
                setCursorHidden(holder, false);
            }
        }
        catch (Throwable ignored)
        {}

        return false;
    }


    private static void pruneStaleTrackpadHolders()
    {
        if (cursorHolders.isEmpty())
        {
            return;
        }

        try
        {
            if (!isMouseButtonPressed(0))
            {
                boolean removed = cursorHolders.removeIf((h) -> h instanceof UINumericInput<?>);

                if (removed && cursorHolders.isEmpty() && MinecraftClient.getInstance().currentScreen != null)
                {
                    long window = getWindow();

                    if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) != GLFW.GLFW_CURSOR_NORMAL)
                    {
                        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
                    }
                }
            }
        }
        catch (Throwable ignored)
        {}
    }

    public static void setStandardCursor(int shape)
    {
        pruneStaleTrackpadHolders();

        long window = getWindow();

        if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) == GLFW.GLFW_CURSOR_DISABLED)
        {
            currentCursorShape = -1;

            return;
        }

        if (currentCursorShape == shape)
        {
            return;
        }

        long cursor = standardCursors.computeIfAbsent(shape, GLFW::glfwCreateStandardCursor);

        GLFW.glfwSetCursor(window, cursor);
        currentCursorShape = shape;
    }

    public static void resetCursor()
    {
        setStandardCursor(GLFW.GLFW_ARROW_CURSOR);
    }


    /**
     * Installs a non-fatal X11 error handler on Linux X11/Xwayland so asynchronous
     * BadWindow/BadDrawable/BadMatch errors (such as GLFW selection replies to a closed
     * requestor window after a shader-compile freeze) do not terminate the JVM via _XDefaultError.
     */
    public static void installX11ErrorHandler()
    {
        if (x11ErrorHandlerInstalled || !isLinuxLike())
        {
            return;
        }

        try
        {
            if (GLFW.glfwGetPlatform() != GLFW.GLFW_PLATFORM_X11)
            {
                return;
            }

            long display = GLFWNativeX11.glfwGetX11Display();
            long setErrorHandler = X11.getLibrary().getFunctionAddress("XSetErrorHandler");

            if (display == 0L || setErrorHandler == 0L)
            {
                return;
            }

            x11ErrorHandler = new X11ErrorHandler();
            previousX11ErrorHandler = JNI.invokePP(x11ErrorHandler.address(), setErrorHandler);
            x11ErrorHandlerInstalled = true;
        }
        catch (Throwable ignored)
        {}
    }


    private static int handleX11Error(long display, long errorEventAddress)
    {
        XErrorEvent event = XErrorEvent.create(errorEventAddress);
        int errorCode = event.error_code() & 0xFF;
        int requestCode = event.request_code() & 0xFF;
        int minorCode = event.minor_code() & 0xFF;
        long resourceId = event.resourceid();

        if (errorCode != X11.BadWindow && errorCode != X11.BadDrawable && errorCode != X11.BadMatch && previousX11ErrorHandler != 0L)
        {
            return JNI.invokePPI(display, errorEventAddress, previousX11ErrorHandler);
        }

        if (x11ErrorLogCount < X11_ERROR_LOG_LIMIT)
        {
            x11ErrorLogCount++;
            LOGGER.warn("[BBS] Ignored non-fatal X11 error (code={}, request={}, minor={}, resource=0x{})",
                errorCode, requestCode, minorCode, Long.toHexString(resourceId));
        }

        return 0;
    }


    private static final class X11ErrorHandler extends Callback implements CallbackI
    {
        private static final FFICIF CIF = APIUtil.apiCreateCIF(
            LibFFI.FFI_DEFAULT_ABI,
            LibFFI.ffi_type_sint32,
            LibFFI.ffi_type_pointer,
            LibFFI.ffi_type_pointer
        );


        private X11ErrorHandler()
        {
            super(CIF);
        }


        @Override
        public FFICIF getCallInterface()
        {
            return CIF;
        }


        @Override
        public void callback(long ret, long args)
        {
            long display = MemoryUtil.memGetAddress(MemoryUtil.memGetAddress(args));
            long errorEvent = MemoryUtil.memGetAddress(MemoryUtil.memGetAddress(args + Pointer.POINTER_SIZE));

            APIUtil.apiClosureRet(ret, handleX11Error(display, errorEvent));
        }
    }
}
