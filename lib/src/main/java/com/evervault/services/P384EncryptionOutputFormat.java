package com.evervault.services;

import com.evervault.contracts.DataHeader;
import com.evervault.contracts.IProvideEncryptedFormat;
import com.evervault.utils.Base64Handler;

public class P384EncryptionOutputFormat implements IProvideEncryptedFormat {
    // TODO(P-384): placeholder. The backend has not defined the P-384 ciphertext format yet. Replace it, and
    // EncryptionServiceBasedOnCurve384R1.AAD_VERSION_NUMBER, with the values that the backend uses before this ships.
    static final String VERSION = "TODOP384";
    private static final String ENCRYPTED_FIELD_FORMAT = "ev:%s%s:%s:%s:%s:$";

    @Override
    public String format(DataHeader header, String iv, String publicKey, String encryptedPayload) {
        String prefix = "";
        if (header != DataHeader.String) {
            prefix = String.format(":%s", header.toString());
        }

        return String.format(ENCRYPTED_FIELD_FORMAT, VERSION, prefix, Base64Handler.removePadding(iv), Base64Handler.removePadding(publicKey), Base64Handler.removePadding(encryptedPayload));
    }
}
