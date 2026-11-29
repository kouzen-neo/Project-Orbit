package mchorse.bbs_mod.importers.types;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.importers.ImporterContext;
import mchorse.bbs_mod.importers.ImporterUtils;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.UIKeys;

import java.io.File;

/**
 * Audio the game can already read is copied into the assets folder as it is: no ffmpeg run, no
 * re-encode, and the original samples survive untouched. Everything else still goes through the
 * transcoders.
 */
public class CopyAudioImporter implements IImporter
{
    /** What the game's own readers take as they are. */
    public static final String[] EXTENSIONS = {".wav", ".ogg", ".oga"};

    @Override
    public IKey getName()
    {
        return UIKeys.IMPORTER_COPY_AUDIO;
    }

    @Override
    public File getDefaultFolder()
    {
        return BBSMod.getAudioFolder();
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
