package com.aalamstudio.compiler;

import android.content.Context;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;

public class BundleRunner {

    /** "OK..." ya "ERROR..." lautata hai. AaptRunner aur DexRunner ke baad chalao. */
    public static String run(Context ctx, String projectDir) {
        try {
            File build = new File(projectDir, "build");
            File protoApk = new File(build, "base-proto.apk");
            if (!protoApk.exists()) return "ERROR: base-proto.apk nahi mili";

            List<File> dex = new ArrayList<>();
            File[] kids = build.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (k.getName().matches("classes\\d*\\.dex")) dex.add(k);
                }
            }
            if (dex.isEmpty()) return "ERROR: build folder mein classes.dex nahi mili";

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

            return "OK: app-unsigned.aab bani (" + aab.length() + " bytes)";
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
