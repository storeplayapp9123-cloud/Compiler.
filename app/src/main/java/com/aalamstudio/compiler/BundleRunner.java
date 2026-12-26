package com.aalamstudio.compiler;

import android.content.Context;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.*;

public class BundleRunner {

    /** "OK..." ya "ERROR..." lautata hai. AaptRunner aur DexRunner ke baad chalao. */
    public static String run(Context ctx, String projectDir) {
        try {
            File build = new File(projectDir, "build");
            File protoApk = new File(build, "base-proto.apk");
            if (!protoApk.exists()) return "ERROR: base-proto.apk nahi mili";

            // dex seedha bani hui APK se nikalo (app + androidx, sab)
            File apk = new File(String.valueOf(FinishRunner.lastApk));
            if (!apk.isFile()) return "ERROR: APK nahi mili: " + apk;
            List<File> dex = new ArrayList<>();
            try (ZipFile zip = new ZipFile(apk)) {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    if (!e.getName().matches("classes\\d*\\.dex")) continue;
                    File f = new File(build, e.getName());
                    try (InputStream in = zip.getInputStream(e);
                         OutputStream o = new FileOutputStream(f)) {
                        byte[] buf = new byte[65536];
                        int r;
                        while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                    }
                    dex.add(f);
                }
            }
            if (dex.isEmpty()) return "ERROR: APK ke andar classes.dex nahi mili";

            File baseZip = new File(build, "base.zip");
            AabBuilder.makeModule(protoApk, dex, baseZip);

            File aab = new File(build, "app-unsigned.aab");
            if (aab.exists() && !aab.delete()) return "ERROR: purani .aab delete nahi hui";

            File jar = asset(ctx, "bundletool/bundletool.jar",
                    new File(ctx.getCodeCacheDir(), "bundletool.jar"));
            ClassLoader loader = new DexClassLoader(jar.getAbsolutePath(),
                    ctx.getCodeCacheDir().getAbsolutePath(), null,
                    Context.class.getClassLoader());

            Class<?> command = loader.loadClass(
                    "com.android.tools.build.bundletool.commands.BuildBundleCommand");
            Method newBuilder = command.getMethod("builder");
            Class<?> builderType = newBuilder.getReturnType();
            Object builder = newBuilder.invoke(null);

            builderType.getMethod("setOutputPath", Path.class).invoke(builder, aab.toPath());

            Method setModules = null;
            for (Method m : builderType.getMethods()) {
                if (m.getName().equals("setModulesPaths")) setModules = m;
            }
            if (setModules == null) return "ERROR: setModulesPaths nahi mila";
            Object modules = setModules.getParameterTypes()[0]
                    .getMethod("of", Object.class)
                    .invoke(null, baseZip.toPath());
            setModules.invoke(builder, modules);

            Object cmd = builderType.getMethod("build").invoke(builder);
            command.getMethod("execute").invoke(cmd);

            KeyMaker.signAab(ctx, aab);

            return "OK: AAB bani aur sign hui (" + aab.length() + " bytes)";
        } catch (Throwable e) {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            return "ERROR: AAB: " + sw;
        }
    }

    private static File asset(Context ctx, String name, File dest) throws IOException {
        if (dest.exists()) {
            dest.setWritable(true);
            dest.delete();
        }
        try (InputStream in = ctx.getAssets().open(name);
             OutputStream o = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        }
        dest.setReadOnly(); // Android 14 ke liye zaroori
        return dest;
    }
}
