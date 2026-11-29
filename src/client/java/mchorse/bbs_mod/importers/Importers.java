package mchorse.bbs_mod.importers;

import mchorse.bbs_mod.importers.types.GIFImporter;
import mchorse.bbs_mod.importers.types.CopyAudioImporter;
import mchorse.bbs_mod.importers.types.CopyVideoImporter;
import mchorse.bbs_mod.importers.types.IImporter;
import mchorse.bbs_mod.importers.types.OldSkinImporter;
import mchorse.bbs_mod.importers.types.PNGImporter;
import mchorse.bbs_mod.importers.types.ToPNGImporter;
import mchorse.bbs_mod.importers.types.ToWAVImporter;
import mchorse.bbs_mod.importers.types.WAVImporter;
import mchorse.bbs_mod.ui.UIKeys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Registry for file importers that are being dragged into the folder.
 *
 * Following importers would be nice to have:
 *
 * - Gif to sequence of PNGs
 * - mp3/mp4/flac/aiff to wav
 * - PNG 1.7 skin to PNG 1.8 skin
 * - Models (as folders, as multiple files, etc.)
 * - Jpeg to PNG
 * - PNG copy
 * - WAV to WAV mono
 */
public class Importers
{
    private final static List<IImporter> importers = new ArrayList<>();

    /**
     * The audio formats the importers claim. Kept here rather than inline so the list is one
     * place to read and to test: a format nobody claims is a file the player cannot import.
     */
    public static final String[] MPEG_AUDIO = {".mp3", ".mp4", ".m4a", ".aac", ".opus", ".wma"};
    public static final String[] FLAC_AUDIO = {".flac"};
    public static final String[] AIFF_AUDIO = {".aiff"};
    public static final String[] IMAGE_FILTER_PATTERNS = {"*.png", "*.jpg", "*.jpeg", "*.webp", "*.gif"};
    public static final String[] AUDIO_FILTER_PATTERNS = {"*.wav", "*.ogg", "*.oga", "*.mp3", "*.mp4", "*.m4a", "*.aac", "*.opus", "*.wma", "*.flac", "*.aiff"};
    public static final String[] VIDEO_FILTER_PATTERNS = {"*.mp4", "*.mov", "*.mkv", "*.webm", "*.avi", "*.m4v"};

    /**
     * Fills the registry. Called by BBS while it initialises, and followed by the event that
     * lets addons add to it.
     */
    public static void setup()
    {
        importers.add(new ToPNGImporter(UIKeys.IMPORTER_JPEG, ".jpg", ".jpeg"));
        importers.add(new ToPNGImporter(UIKeys.IMPORTER_WEBP, ".webp"));
        /* Before the transcoders: audio the game reads as-is is copied, never re-encoded. */
        importers.add(new CopyAudioImporter());
        importers.add(new ToWAVImporter(UIKeys.IMPORTER_MPEG, MPEG_AUDIO));
        importers.add(new ToWAVImporter(UIKeys.IMPORTER_FLAC, FLAC_AUDIO));
        importers.add(new ToWAVImporter(UIKeys.IMPORTER_AIFF, AIFF_AUDIO));
        importers.add(new GIFImporter());
        importers.add(new OldSkinImporter());
        importers.add(new PNGImporter());
        importers.add(new WAVImporter());
        importers.add(new CopyVideoImporter());
    }

    /**
     * Adds an importer — what happens to a file of some type dragged into an assets folder.
     *
     * <p>The javadoc above has called this class a registry since it was written; until now it
     * was one only for BBS itself.</p>
     */
    public static void register(IImporter importer)
    {
        importers.add(importer);
    }

    public static List<IImporter> getImporters()
    {
        return Collections.unmodifiableList(importers);
    }
}