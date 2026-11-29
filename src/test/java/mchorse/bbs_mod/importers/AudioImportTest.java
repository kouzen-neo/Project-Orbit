package mchorse.bbs_mod.importers;

import mchorse.bbs_mod.audio.AudioReader;
import mchorse.bbs_mod.importers.types.CopyAudioImporter;
import mchorse.bbs_mod.importers.types.CopyVideoImporter;
import mchorse.bbs_mod.importers.types.ToWAVImporter;
import mchorse.bbs_mod.l10n.keys.IKey;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Which importer claims a dropped audio file, without starting Minecraft. Pins the extension
 * tables the registry is built from: a format nobody claims is a file the player silently cannot
 * import, and a format copied without a transcoder has to be one the game can read.
 */
public class AudioImportTest
{
    private static int failures;


    public static void main(String[] args)
    {
        CopyAudioImporter copy = new CopyAudioImporter();
        ToWAVImporter mpeg = new ToWAVImporter(IKey.constant("mpeg"), Importers.MPEG_AUDIO);
        ToWAVImporter flac = new ToWAVImporter(IKey.constant("flac"), Importers.FLAC_AUDIO);
        ToWAVImporter aiff = new ToWAVImporter(IKey.constant("aiff"), Importers.AIFF_AUDIO);

        for (String extension : CopyAudioImporter.EXTENSIONS)
        {
            check(copy.canImport(context(extension)), extension + " is copied");
            check(!copy.needsFFMpeg(), extension + " imports without ffmpeg");
            check(AudioReader.isSupported(("audio/test" + extension).toLowerCase(Locale.ROOT)), extension + " is listed and readable");
        }

        for (String extension : Importers.MPEG_AUDIO)
        {
            check(mpeg.canImport(context(extension)), extension + " is transcoded");
            check(AudioReader.isSupported(("audio/test" + extension).toLowerCase(Locale.ROOT)), extension + " is listed and readable");
        }

        for (String extension : Importers.FLAC_AUDIO)
        {
            check(flac.canImport(context(extension)), extension + " is transcoded");
            check(AudioReader.isSupported(("audio/test" + extension).toLowerCase(Locale.ROOT)), extension + " is listed and readable");
        }

        for (String extension : Importers.AIFF_AUDIO)
        {
            check(aiff.canImport(context(extension)), extension + " is transcoded");
            check(AudioReader.isSupported(("audio/test" + extension).toLowerCase(Locale.ROOT)), extension + " is listed and readable");
        }

        check(mpeg.needsFFMpeg() && flac.needsFFMpeg() && aiff.needsFFMpeg(), "transcoders ask for ffmpeg");
        check(!copy.canImport(context(".mp3")), "a compressed format is never copied blindly");
        check(!mpeg.canImport(context(".txt")), "an unrelated file is not claimed");
        check(!copy.canImport(context(".wav", ".mp3")), "a mixed drop is not copied blindly");
        check(!AudioReader.isSupported("audio/readme.txt"), "text files are not listed as audio");
        check(!AudioReader.isSupported("audio/cover.png"), "image files are not listed as audio");
        check(AudioReader.isSupported("audio/TRACK.MP3".toLowerCase(Locale.ROOT)), "uppercase audio extension is supported");

        checkVideoAndClipboardImport();

        if (failures > 0)
        {
            throw new AssertionError(failures + " audio import checks failed");
        }

        System.out.println("AudioImportTest: all checks passed!");
    }


    private static void checkVideoAndClipboardImport()
    {
        CopyVideoImporter video = new CopyVideoImporter();

        for (String extension : CopyVideoImporter.EXTENSIONS)
        {
            check(video.canImport(context(extension)), extension + " is claimed by video importer");
            check(!video.needsFFMpeg(), extension + " imports without ffmpeg");
        }

        check(!video.canImport(context(".mp4")), "mp4 keeps existing audio transcoder precedence");
        check(!ImporterUtils.checkFileExtension(Collections.emptyList(), ".png"), "empty drop list is never claimed");

        File tempDir = null;

        try
        {
            tempDir = Files.createTempDirectory("bbs-import-test").toFile();

            File spaced = new File(tempDir, "my clip.png");
            File audio = new File(tempDir, "track.ogg");
            File dest = new File(tempDir, "dest");

            Files.writeString(spaced.toPath(), "png");
            Files.writeString(audio.toPath(), "ogg");

            String uriList = "# comment\r\n" + spaced.toURI() + "\r\n" + audio.toURI() + "\r\n" + spaced.toURI() + "\r\nfile:///nonexistent/missing.png";
            List<File> parsedUris = ImporterUtils.parseClipboardFiles(uriList);

            check(parsedUris.size() == 2 && parsedUris.get(0).equals(spaced) && parsedUris.get(1).equals(audio), "text/uri-list parses spaced URIs, ignores comments, deduplicates, and filters missing files");

            String gnomeCopied = "copy\n" + spaced.toURI() + "\n\"" + audio.getAbsolutePath() + "\"\n'" + tempDir.getAbsolutePath() + "'";
            List<File> parsedGnome = ImporterUtils.parseClipboardFiles(gnomeCopied);

            check(parsedGnome.size() == 2 && parsedGnome.get(0).equals(spaced) && parsedGnome.get(1).equals(audio), "x-special/gnome-copied-files parses copy header, quoted paths, and ignores directories");

            List<File> firstCopy = ImporterUtils.copyFiles(Collections.singletonList(audio), dest);
            List<File> secondCopy = ImporterUtils.copyFiles(Collections.singletonList(audio), dest);

            check(firstCopy.size() == 1 && firstCopy.get(0).getName().equals("track.ogg"), "copyFiles preserves filename on first import");
            check(secondCopy.size() == 1 && !secondCopy.get(0).getName().equals("track.ogg") && secondCopy.get(0).isFile(), "copyFiles avoids overwriting existing file on collision");
        }
        catch (IOException e)
        {
            check(false, "temporary file checks threw IOException: " + e.getMessage());
        }
        finally
        {
            deleteRecursively(tempDir);
        }
    }


    private static void deleteRecursively(File file)
    {
        if (file == null || !file.exists())
        {
            return;
        }

        File[] children = file.listFiles();

        if (children != null)
        {
            for (File child : children)
            {
                deleteRecursively(child);
            }
        }

        file.delete();
    }


    private static ImporterContext context(String extension)
    {
        return new ImporterContext(files(extension), null);
    }


    private static ImporterContext context(String extension, String other)
    {
        List<File> files = files(extension);

        files.add(new File("/tmp/sound" + other));

        return new ImporterContext(files, null);
    }


    private static List<File> files(String extension)
    {
        List<File> files = new ArrayList<>();

        files.add(new File("/tmp/sound" + extension));

        return files;
    }


    private static void check(boolean condition, String description)
    {
        if (!condition)
        {
            failures += 1;
            System.err.println("FAIL: " + description);
        }
        else
        {
            System.out.println("PASS: " + description);
        }
    }
}
