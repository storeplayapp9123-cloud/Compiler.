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

    public static String compile(Context ctx, File src, File out, String cp) {
        StringBuilder diag = new StringBuilder("BUILD v4\n");
        try {
            File home = new File(ctx.getCodeCacheDir(), "kotlin-home");
            File lib = new File(home, "lib");
            lib.mkdirs();

            File jar = asset(ctx, "kotlin-compiler.jar",
                    new File(ctx.getCodeCacheDir(), "kotlin-compiler.jar"));
            File stdlib = asset(ctx, "kotlin-stdlib.jar", new File(lib, "kotlin-stdlib.jar"));
            new File(lib, "kotlin-reflect.jar").createNewFile();
            new File(lib, "kotlin-script-runtime.jar").createNewFile();
            out.mkdirs();

            // Compiler ko chalne ke liye extra dex jar (annotations, trove4j, ...)
            String dexPath = jar.getAbsolutePath();
            try {
                File extra = asset(ctx, "extra-deps-dex.jar",
                        new File(ctx.getCodeCacheDir(), "extra-deps-dex.jar"));
                dexPath += File.pathSeparator + extra.getAbsolutePath();
            } catch (Throwable e) {
                diag.append("WARNING: extra-deps-dex.jar assets/kotlin mein nahi mili: ")
                    .append(e).append('\n');
            }
            diag.append("DEX PATH: ").append(dexPath).append('\n');

            LinkedHashSet<String> cpSet = new LinkedHashSet<>();
            for (String p : cp.split(File.pathSeparator)) {
                if (!p.trim().isEmpty() && new File(p).exists()) cpSet.add(p);
            }
            cpSet.add(stdlib.getAbsolutePath());
            String cleanCp = String.join(File.pathSeparator, cpSet);

            List<String> a = new ArrayList<>();
            a.add(src.getAbsolutePath());
            Collections.addAll(a,
                    "-kotlin-home", home.getAbsolutePath(),
                    "-Xintellij-plugin-root=" + jar.getAbsolutePath(),
                    "-d", out.getAbsolutePath(),
                    "-classpath", cleanCp,
                    "-no-jdk", "-no-stdlib", "-no-reflect",
                    "-jvm-target", "1.8",
                    "-Xskip-metadata-version-check");

            System.setProperty("java.awt.headless", "true");
            System.setProperty("kotlin.environment.keepalive", "true");

            ClassLoader loader = new DexClassLoader(dexPath,
                    ctx.getCodeCacheDir().getAbsolutePath(), null,
                    Context.class.getClassLoader());
            Class<?> c = loader.loadClass("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler");
            final Object compiler = c.getDeclaredConstructor().newInstance();
            final Method exec = c.getMethod("exec", PrintStream.class, String[].class);

            ByteArrayOutputStream log = new ByteArrayOutputStream();
            final PrintStream ps = new PrintStream(log, true, "UTF-8");
            final String[] result = new String[1];
            final String[] argv = a.toArray(new String[0]);

            Thread t = new Thread(null, () -> {
                try {
                    result[0] = String.valueOf(exec.invoke(compiler, ps, (Object) argv));
                } catch (Throwable e) {
                    Throwable r = e.getCause() != null ? e.getCause() : e;
                    StringWriter sw = new StringWriter();
                    r.printStackTrace(new PrintWriter(sw));
                    result[0] = sw.toString();
                }
            }, "kotlinc", 64L * 1024 * 1024);
            t.start();
            t.join();
            ps.flush();

            return "OK".equals(result[0])
                    ? "OK"
                    : "ERROR: Kotlin: " + result[0] + "\n" + log.toString("UTF-8")
                      + "\n--- DEBUG ---\n" + diag;
        } catch (Throwable e) {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            return "ERROR: Kotlin: " + sw + "\n--- DEBUG ---\n" + diag;
        }
    }

    private static File asset(Context ctx, String name, File dest) throws IOException {
        if (dest.exists()) {
            dest.setWritable(true);
            dest.delete();
        }
        dest.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open("kotlin/" + name);
             OutputStream o = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        }
        dest.setReadOnly(); // Android 14 ke liye zaroori
        return dest;
    }
}
