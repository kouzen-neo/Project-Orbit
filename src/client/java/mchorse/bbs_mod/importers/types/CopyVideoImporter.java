package mchorse.bbs_mod.importers.types;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.importers.ImporterContext;
import mchorse.bbs_mod.importers.ImporterUtils;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.UIKeys;

import java.io.File;

/**
 * Copies dropped video containers into the assets video folder without transcoding.
 */
public class CopyVideoImporter implements IImporter
{
    public static final String[] EXTENSIONS = {".mov", ".mkv", ".webm", ".avi", ".m4v"};


    @Override
    public IKey getName()
    {
        return UIKeys.IMPORTER_VIDEO;
    }


    @Override
    public File getDefaultFolder()
    {
        return BBSMod.getAssetsPath("video");
    }


    @Override
    public boolean canImport(ImporterContext context)
    {
        return ImporterUtils.checkFileExtension(context.files, EXTENSIONS);
    }


    @Override
    public boolean needsFFMpeg()
    {
        return false;
    }


    @Override
    public void importFiles(ImporterContext context)
    {
        ImporterUtils.copyFiles(context.files, context.getDestination(this));
    }
}
