package mchorse.bbs_mod.importers;

import mchorse.bbs_mod.utils.IOUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class ImporterUtils
{
    public static boolean checkFileExtension(List<File> files, String... extensions)
    {
        if (files == null || files.isEmpty())
        {
            return false;
        }

        for (File file : files)
        {
            String name = file.getName().toLowerCase();
            boolean hasAny = false;

            for (String extension : extensions)
            {
                if (name.endsWith(extension))
                {
                    hasAny = true;
                }
            }

            if (!hasAny)
            {
                return false;
            }
        }

        return true;
    }


    public static String getName(File directory, String name)
    {
        return IOUtils.findNonExistingFile(new File(directory, name)).getName();
    }


    /**
     * Copy files into the destination directory without overwriting existing entries.
     */
    public static List<File> copyFiles(List<File> files, File destination)
    {
        List<File> targets = new ArrayList<>();

        if (files == null || files.isEmpty() || destination == null)
        {
            return targets;
        }

        destination.mkdirs();

        for (File file : files)
        {
            if (file == null || !file.isFile())
            {
                continue;
            }

            try
            {
                File target = new File(destination, getName(destination, file.getName()));

                if (target.isFile() && target.getCanonicalPath().equals(file.getCanonicalPath()))
                {
                    targets.add(target);
                    continue;
                }

                Files.copy(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                targets.add(target);
            }
            catch (Exception e)
            {
                e.printStackTrace();
            }
        }

        return targets;
    }


    /**
     * Parse clipboard text (plain paths, {@code text/uri-list}, or
     * {@code x-special/gnome-copied-files}) into existing local files.
     */
    public static List<File> parseClipboardFiles(String clipboard)
    {
        Set<File> files = new LinkedHashSet<>();

        if (clipboard == null || clipboard.isBlank())
        {
            return new ArrayList<>();
        }

        String[] lines = clipboard.split("\\r?\\n");
        boolean firstLine = true;

        for (String rawLine : lines)
        {
            String line = rawLine.trim();

            if (firstLine && ("copy".equals(line) || "cut".equals(line)))
            {
                firstLine = false;
                continue;
            }

            firstLine = false;

            if (line.isEmpty() || line.startsWith("#"))
            {
                continue;
            }

            File file = parseClipboardEntry(line);

            if (file != null && file.isFile())
            {
                files.add(file);
            }
        }

        return new ArrayList<>(files);
    }


    private static File parseClipboardEntry(String line)
    {
        String value = unquote(line);

        if (value.isEmpty())
        {
            return null;
        }

        if (value.startsWith("file://"))
        {
            try
            {
                return new File(URI.create(value));
            }
            catch (Exception ignored)
            {
                String path = value.substring("file://".length());

                if (path.startsWith("localhost/"))
                {
                    path = path.substring("localhost".length());
                }

                return new File(decodePercent(path));
            }
        }

        return new File(value);
    }


    private static String unquote(String value)
    {
        if (value.length() >= 2)
        {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);

            if ((first == '"' && last == '"') || (first == '\'' && last == '\''))
            {
                return value.substring(1, value.length() - 1);
            }
        }

        return value;
    }


    private static String decodePercent(String input)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(input.length());
        int length = input.length();
        int i = 0;

        while (i < length)
        {
            char c = input.charAt(i);

            if (c == '%' && i + 2 < length)
            {
                int high = Character.digit(input.charAt(i + 1), 16);
                int low = Character.digit(input.charAt(i + 2), 16);

                if (high >= 0 && low >= 0)
                {
                    bytes.write((high << 4) | low);
                    i += 3;
                    continue;
                }
            }

            byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);

            bytes.write(utf8, 0, utf8.length);
            i += 1;
        }

        return bytes.toString(StandardCharsets.UTF_8);
    }
}