package com.archos.filecorelibrary.smbj;

import com.hierynomus.security.Mac;
import com.hierynomus.security.SecurityException;
import com.hierynomus.security.bc.BCSecurityProvider;
import com.hierynomus.security.jce.JceMac;

import java.security.Provider;

/** Use the platform MAC for signed SMB reads when the Android provider supports it. */
final class SmbSigningProvider extends BCSecurityProvider {
    private final Provider aesCmac = findProvider("AESCMAC");
    private final Provider hmacSha256 = findProvider("HmacSHA256");

    private static Provider findProvider(String algorithm) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance(algorithm);
            mac.init(new javax.crypto.spec.SecretKeySpec(new byte[16], algorithm));
            return mac.getProvider();
        } catch (java.security.GeneralSecurityException unavailable) {
            return null;
        }
    }

    @Override
    public Mac getMac(String algorithm) {
        Provider provider = null;
        if ("AESCMAC".equalsIgnoreCase(algorithm)) provider = aesCmac;
        if ("HmacSHA256".equalsIgnoreCase(algorithm)) provider = hmacSha256;
        if (provider != null) {
            try {
                return new JceMac(algorithm, provider, null);
            } catch (SecurityException unavailable) {
                // The platform provider may have changed since SMB client initialization.
            }
        }
        return super.getMac(algorithm);
    }
}
