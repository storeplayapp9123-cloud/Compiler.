package com.aalamstudio.compiler;

import android.content.Context;
import android.content.SharedPreferences;
import com.android.apksig.ApkSigner;
import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.*;
import java.util.*;

public class KeyMaker {

    public static void signAab(Context ctx, File aab) throws Exception {
        File file = new File(ctx.getFilesDir(), "upload.p12");
        SharedPreferences sp = ctx.getSharedPreferences("keys", Context.MODE_PRIVATE);
        KeyStore ks = KeyStore.getInstance("PKCS12");

        if (!file.exists()) {
            String pass = new BigInteger(130, new SecureRandom()).toString(32);
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            ks.load(null, null);
            ks.setKeyEntry("upload", kp.getPrivate(), pass.toCharArray(),
                    new java.security.cert.Certificate[]{certificate(kp)});
            if (!sp.edit().putString("pass", pass).commit())
                throw new IOException("password save nahi hua");
            try (OutputStream o = new FileOutputStream(file)) {
                ks.store(o, pass.toCharArray());
            }
        }

        char[] pass = sp.getString("pass", "").toCharArray();
        try (InputStream in = new FileInputStream(file)) {
            ks.load(in, pass);
        }

        ApkSigner.SignerConfig cfg = new ApkSigner.SignerConfig.Builder("upload",
                (PrivateKey) ks.getKey("upload", pass),
                Collections.singletonList((X509Certificate) ks.getCertificate("upload"))).build();

        File tmp = new File(aab.getParentFile(), "signed.aab");
        tmp.delete();
        new ApkSigner.Builder(Collections.singletonList(cfg))
                .setInputApk(aab)
                .setOutputApk(tmp)
                .setMinSdkVersion(24)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(false)
                .setV3SigningEnabled(false)
                .build()
                .sign();
        if (!aab.delete() || !tmp.renameTo(aab)) throw new IOException("AAB save nahi hui");
    }

    // self-signed certificate (2056 tak valid)
    private static X509Certificate certificate(KeyPair kp) throws Exception {
        byte[] alg = der(0x30, der(0x06, new byte[]{42, (byte) 134, 72, (byte) 134,
                (byte) 247, 13, 1, 1, 11}), der(0x05));
        byte[] name = der(0x30, der(0x31, der(0x30, der(0x06, new byte[]{85, 4, 3}),
                der(0x0C, "Aalam Upload".getBytes("UTF-8")))));
        byte[] valid = der(0x30, der(0x17, "260101000000Z".getBytes("UTF-8")),
                der(0x18, "20560101000000Z".getBytes("UTF-8")));
        byte[] tbs = der(0x30, der(0x02, BigInteger.valueOf(System.currentTimeMillis()).toByteArray()),
                alg, name, valid, name, kp.getPublic().getEncoded());

        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(kp.getPrivate());
        s.update(tbs);
        byte[] cert = der(0x30, tbs, alg, der(0x03, new byte[]{0}, s.sign()));
        return (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(cert));
    }

    private static byte[] der(int tag, byte[]... parts) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] p : parts) body.write(p);
        int n = body.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (n < 128) out.write(n);
        else if (n < 256) { out.write(0x81); out.write(n); }
        else { out.write(0x82); out.write(n >> 8); out.write(n); }
        body.writeTo(out);
        return out.toByteArray();
    }
}
