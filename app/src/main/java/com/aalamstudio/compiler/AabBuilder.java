package com.aalamstudio.compiler;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public class AabBuilder {

    public static void makeModule(File protoApk, List<File> dexFiles, File out) throws IOException {
        try (ZipFile in = new ZipFile(protoApk);
             ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(out))) {
            for (ZipEntry e : Collections.list(in.entries())) {
                if (e.isDirectory()) continue;
                String n = e.getName();
                // purani dex skip, neeche alag se judti hai
                if (n.endsWith(".dex") && !n.contains("/")) continue;
                if (n.equals("AndroidManifest.xml")) n = "manifest/" + n;
                else if (!n.equals("resources.pb") && !n.startsWith("res/")
                        && !n.startsWith("assets/") && !n.startsWith("lib/"))
                    n = "root/" + n;
                try (InputStream is = in.getInputStream(e)) {
                    add(zos, n, is);
                }
            }
            for (File d : dexFiles) {
                try (InputStream is = new FileInputStream(d)) {
                    add(zos, "dex/" + d.getName(), is);
                }
            }
        }
    }

    private static void add(ZipOutputStream zos, String name, InputStream is) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        byte[] b = new byte[8192];
        for (int r; (r = is.read(b)) != -1; ) zos.write(b, 0, r);
        zos.closeEntry();
    }
}
