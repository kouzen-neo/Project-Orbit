package mchorse.bbs_mod.ui.framework;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSResources;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.client.PixelArt;
import mchorse.bbs_mod.graphics.window.Window;
import mchorse.bbs_mod.importers.IImportPathProvider;
import mchorse.bbs_mod.importers.ImporterContext;
import mchorse.bbs_mod.importers.Importers;
import mchorse.bbs_mod.importers.types.IImporter;
import mchorse.bbs_mod.mixin.client.RenderTickCounterAccessor;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.utils.IFileDropListener;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.utils.FFMpegUtils;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class UIScreen extends Screen implements IFileDropListener
{
    private UIBaseMenu menu;
    private UIRenderingContext context;

    public static void open(UIBaseMenu menu)
    {
        MinecraftClient.getInstance().setScreen(new UIScreen(Text.empty(), menu));
    }

    public static UIBaseMenu getCurrentMenu()
    {
        Screen currentScreen = MinecraftClient.getInstance().currentScreen;

        if (currentScreen instanceof UIScreen uiScreen)
        {
            return uiScreen.menu;
        }

        return null;
    }


    /**
     * Import local files through the registered {@link Importers} pipeline.
     * Falls back to per-file dispatch when a mixed selection is passed.
     */
    public static boolean importFiles(UIBaseMenu menu, List<File> files, File explicitDirectory)
    {
        List<File> existing = new ArrayList<>();

        if (files != null)
        {
            for (File file : files)
            {
                if (file != null && file.exists())
                {
                    existing.add(file);
                }
            }
        }

        if (existing.isEmpty())
        {
            return false;
        }

        File directory = explicitDirectory;
        boolean open = explicitDirectory == null;

        if (directory == null && menu != null)
        {
            for (IImportPathProvider provider : menu.getRoot().getChildren(IImportPathProvider.class))
            {
                directory = provider.getImporterPath();

                if (directory != null)
                {
                    open = false;

                    break;
                }
            }
        }

        if (importBatch(menu, existing, directory, open))
        {
            return true;
        }

        if (existing.size() > 1)
        {
            boolean importedAny = false;

            for (File file : existing)
            {
                importedAny |= importBatch(menu, Collections.singletonList(file), directory, open);
            }

            return importedAny;
        }

        return false;
    }


    private static boolean importBatch(UIBaseMenu menu, List<File> files, File directory, boolean open)
    {
        ImporterContext context = new ImporterContext(files, directory);
        boolean ffmpeg = FFMpegUtils.checkFFMPEG();

        for (IImporter importer : Importers.getImporters())
        {
            if (!importer.canImport(context))
            {
                continue;
            }

            /* A copy needs no encoder: only the importers that really run ffmpeg are held
             * back by a missing or misconfigured one. */
            if (importer.needsFFMpeg() && !ffmpeg)
            {
                if (menu != null)
                {
                    menu.context.notifyError(UIKeys.IMPORTER_FFMPEG_NOTIFICATION);
                }

                return true;
            }

            importer.importFiles(context);
            BBSResources.markAssetsChanged();

            if (open && BBSSettings.openFolderOnImport.get())
            {
                UIUtils.openFolder(context.getDestination(importer));
            }

            if (menu != null)
            {
                menu.context.notifySuccess(UIKeys.IMPORTER_SUCCESS_NOTIFICATION.format(importer.getName()));
            }

            return true;
        }

        return false;
    }

    public UIScreen(Text title, UIBaseMenu menu)
    {
        super(title);

        MinecraftClient mc = MinecraftClient.getInstance();

        this.client = mc;
        this.menu = menu;
        this.context = new UIRenderingContext(new DrawContext(mc, mc.getBufferBuilders().getEntityVertexConsumers()));

        this.menu.context.setup(this.context);
    }

    public void update()
    {
        this.menu.update();
    }

    public void renderInWorld(WorldRenderContext context)
    {
        this.menu.renderInWorld(context);
    }

    @Override
    public void filesDragged(List<Path> paths)
    {
        super.filesDragged(paths);

        String[] filePaths = new String[paths.size()];
        int i = 0;

        for (Path path : paths)
        {
            filePaths[i] = path.toAbsolutePath().toString();

            i += 1;
        }

        this.acceptFilePaths(filePaths);
    }

    @Override
    public void removed()
    {
        BBSModClient.setCustomGUIScale(false);
        MinecraftClient.getInstance().onResolutionChanged();

        super.removed();

        this.menu.onClose(null);

        if (this.menu.canHideHUD())
        {
            MinecraftClient.getInstance().options.hudHidden = false;
        }
    }

    @Override
    public void onDisplayed()
    {
        BBSModClient.setCustomGUIScale(true);
        MinecraftClient.getInstance().onResolutionChanged();

        super.onDisplayed();

        this.menu.onOpen(null);

        if (this.menu.canHideHUD())
        {
            MinecraftClient.getInstance().options.hudHidden = true;
        }
    }

    @Override
    public boolean shouldPause()
    {
        return this.menu.canPause();
    }

    @Override
    protected void init()
    {
        super.init();

        this.menu.resize(this.width, this.height);
    }

    @Override
    public void resize(MinecraftClient client, int width, int height)
    {
        super.resize(client, width, height);

        this.menu.resize(width, height);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        try
        {
            return this.menu.mouseClicked((int) mouseX, (int) mouseY, button);
        }
        catch (RuntimeException | Error e)
        {
            return this.report("mouse click", e);
        }
    }

    /**
     * Log a failure of an input handler before Minecraft wraps it into a crash report: building
     * that report can itself fail (a mixin of another mod loading a class mid-transformation),
     * and then the original stack is gone with it.
     */
    private boolean report(String action, Throwable e)
    {
        System.err.println("[BBS UI] Unhandled exception on " + action + " in " + this.menu.getClass().getSimpleName());
        e.printStackTrace();

        if (e instanceof RuntimeException runtime)
        {
            throw runtime;
        }

        throw (Error) e;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
    {
        return this.menu.mouseScrolled((int) mouseX, (int) mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button)
    {
        try
        {
            return this.menu.mouseReleased((int) mouseX, (int) mouseY, button);
        }
        catch (RuntimeException | Error e)
        {
            return this.report("mouse release", e);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers)
    {
        try
        {
            if (this.menu.handleKey(keyCode, scanCode, BBSRendering.lastAction, modifiers))
            {
                return true;
            }

            if (BBSRendering.lastAction == GLFW.GLFW_PRESS && keyCode == GLFW.GLFW_KEY_V && Window.isCtrlPressed() && !Window.isShiftPressed() && !Window.isAltPressed() && this.menu.context.activeElement == null)
            {
                List<File> files = Window.getClipboardFiles();

                if (!files.isEmpty())
                {
                    return importFiles(this.menu, files, null);
                }
            }

            return false;
        }
        catch (RuntimeException | Error e)
        {
            return this.report("key press", e);
        }
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers)
    {
        return this.menu.handleKey(keyCode, scanCode, GLFW.GLFW_RELEASE, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers)
    {
        this.menu.handleTextInput(chr);

        return true;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta)
    {}

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        /* Text is drawn with vanilla's programs, which are shared with the
         * world's text, so the pixel art ones are only allowed for the span
         * where BBS's UI is what's being drawn */
        PixelArt.setDrawingUI(true);

        try
        {
            super.render(context, mouseX, mouseY, delta);

            RenderTickCounter tick = this.client.getRenderTickCounter();

            this.menu.context.setTransition(tick instanceof RenderTickCounterAccessor accessor ? accessor.bbs$getTickDelta() : tick.getTickDelta(false));
            this.menu.renderMenu(this.context, mouseX, mouseY);
            this.menu.context.render.executeRunnables();
        }
        finally
        {
            PixelArt.setDrawingUI(false);
        }
    }

    @Override
    public void acceptFilePaths(String[] paths)
    {
        if (this.menu != null && paths != null)
        {
            List<File> files = new ArrayList<>();

            for (String path : paths)
            {
                files.add(new File(path));
            }

            importFiles(this.menu, files, null);
        }
    }
}