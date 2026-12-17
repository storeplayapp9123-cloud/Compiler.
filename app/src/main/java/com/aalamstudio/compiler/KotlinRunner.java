package com.aalamstudio.compiler;

import android.content.Context;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.lang.reflect.Method;
import java.util.*;

public class KotlinRunner {

    public static boolean hasKotlin(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return false;
        for (File k : kids) {
            if (k.isDirectory() ? hasKotlin(k) : k.getName().endsWith(".kt")) return true;
        }
        return false;
    }

    public static String compile(Context ctx, File src, File gen, File out, String cp) {
        try {
            File jar = asset(ctx, "kotlin-compiler.jar");
            File stdlib = asset(ctx, "kotlin-stdlib.jar");

            List<String> a = new ArrayList<>();
            a.add(src.getAbsolutePath());
            if (gen.isDirectory()) a.add(gen.getAbsolutePath());
            Collections.addAll(a, "-d", out.getAbsolutePath(),
                    "-classpath", cp + File.pathSeparator + stdlib.getAbsolutePath(),
                    "-no-jdk", "-no-stdlib", "-no-reflect", "-jvm-target", "1.8");

            ClassLoader loader = new DexClassLoader(jar.getAbsolutePath(),
                    ctx.getCodeCacheDir().getAbsolutePath(), null,
                    Context.class.getClassLoader());
            Class<?> c = loader.loadClass("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler");
            Object compiler = c.getDeclaredConstructor().newInstance();
            Method exec = c.getMethod("exec", PrintStream.class, String[].class);

            ByteArrayOutputStream log = new ByteArrayOutputStream();
            String[] result = new String[1];
            Thread t = new Thread(null, () -> {
                try {
                    result[0] = String.valueOf(exec.invoke(compiler,
                            new PrintStream(log), a.toArray(new String[0])));
                } catch (Throwable e) {
                    Throwable r = e.getCause() != null ? e.getCause() : e;
                    result[0] = r.toString();
                }
            }, "kotlinc", 64L * 1024 * 1024);
            t.start();
            t.join();

            return "OK".equals(result[0]) ? "OK" : "ERROR: Kotlin: " + result[0] + "\n" + log;
        } catch (Throwable e) {
            return "ERROR: Kotlin: " + e;
        }
    }

    private static File asset(Context ctx, String name) throws IOException {
        File f = new File(ctx.getCodeCacheDir(), name);
        if (f.exists()) f.delete();
        try (InputStream in = ctx.getAssets().open("kotlin/" + name);
             OutputStream o = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        }
        f.setReadOnly(); // Android 14 ke liye zaroori
        return f;
    }
}
