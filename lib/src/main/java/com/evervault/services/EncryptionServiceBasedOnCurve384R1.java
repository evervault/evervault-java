package com.evervault.services;

import com.evervault.contracts.IProvideEncryptedFormat;
import com.evervault.exceptions.NotImplementedException;
import com.evervault.models.CurveConstants;
import com.evervault.models.Secp384r1Constants;

/**
 * Encrypts with NIST P-384. P-384 has no format without metadata: every value is encrypted with metadata and the v2
 * AAD, as in the other Evervault SDKs.
 */
public class EncryptionServiceBasedOnCurve384R1 extends EncryptionService {
    protected static final String CURVE_NAME_384R1 = "secp384r1";

    // TODO(P-384): placeholder. The backend has not defined the P-384 ciphertext format yet. Replace it, and the
    // version in P384EncryptionOutputFormat, with the values that the backend uses before this ships.
    static final int AAD_VERSION_NUMBER = 2;

    public EncryptionServiceBasedOnCurve384R1(IProvideEncryptedFormat encryptFormatProvider) {
        super(encryptFormatProvider);
    }

    @Override
    protected String getCurveName() {
        return CURVE_NAME_384R1;
    }

    @Override
    protected String getKeyAgreementAlgorithm() throws NotImplementedException {
        return KEY_AGREEMENT_ALGORITHM;
    }

    @Override
    protected String getKeyGeneratorAlgorithm() throws NotImplementedException {
        return ELLIPTIC_CURVE_ALGORITHM;
    }

    @Override
    protected CurveConstants getCurveConstants() {
        return new Secp384r1Constants();
    }

    @Override
    protected boolean usesMetadataFormat() {
        return true;
    }

    @Override
    protected int getAadVersionNumber() {
        return AAD_VERSION_NUMBER;
    }
}
