package com.evervault;

import com.evervault.contracts.*;
import com.evervault.exceptions.EvervaultException;
import com.evervault.exceptions.HttpFailureException;
import com.evervault.exceptions.MissingCurveKeyException;
import com.evervault.exceptions.NotPossibleToHandleDataTypeException;
import com.evervault.models.CagePublicKey;
import com.evervault.models.GeneratedSharedKey;
import com.evervault.services.EncryptionService;
import com.evervault.services.EncryptionServiceFactory;
import com.evervault.services.EvervaultService;
import com.evervault.utils.EcdhCurve;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Decrypts the SDK's output with the JDK's own EC and AES providers, without the SDK's crypto code. The KDF input is
 * the ephemeral key in a SubjectPublicKeyInfo with explicit curve parameters. These prefixes are from
 * `openssl ec -pubout -param_enc explicit -outform DER`, not from the SDK's curve constants.
 */
class WhenUsingCurvesTests {
    private static final String P256_EXPLICIT_SPKI_PREFIX =
        "3082014b3082010306072a8648ce3d02013081f7020101302c06072a8648ce3d0101022100ffffffff00000001000000" +
        "000000000000000000ffffffffffffffffffffffff305b0420ffffffff00000001000000000000000000000000ffffff" +
        "fffffffffffffffffc04205ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b031500c49d" +
        "360886e704936a6678e1139d26b7819f7e900441046b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a139" +
        "45d898c2964fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5022100ffffffff00000000" +
        "ffffffffffffffffbce6faada7179e84f3b9cac2fc632551020101034200";
    private static final String P384_EXPLICIT_SPKI_PREFIX =
        "308201cc3082016406072a8648ce3d020130820157020101303c06072a8648ce3d0101023100ffffffffffffffffffff" +
        "fffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000ffffffff307b0430ffffffffffff" +
        "fffffffffffffffffffffffffffffffffffffffffffffffffffeffffffff0000000000000000fffffffc0430b3312fa7" +
        "e23ee7e4988e056be3f82d19181d9c6efe8141120314088f5013875ac656398d8a2ed19d2a85c8edd3ec2aef031500a3" +
        "35926aa319a27a1d00896a6773a4827acdac73046104aa87ca22be8b05378eb1c71ef320ad746e1d3b628ba79b9859f7" +
        "41e082542a385502f25dbf55296c3a545e3872760ab73617de4a96262c6f5d9e98bf9292dc29f8f41dbd289a147ce9da" +
        "3113b5f0b8c00a60b1ce1d7e819d7a431d7c90ea0e5f023100ffffffffffffffffffffffffffffffffffffffffffffff" +
        "ffc7634d81f4372ddf581a0db248b0a77aecec196accc52973020101036200";

    private static KeyPair generateAppKey(String curveName) throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec(curveName));
        return generator.generateKeyPair();
    }

    private static int coordinateLength(ECParameterSpec params) {
        return (params.getCurve().getField().getFieldSize() + 7) / 8;
    }

    private static byte[] unsigned(BigInteger value, int length) {
        byte[] bytes = value.toByteArray();
        byte[] result = new byte[length];
        int copy = Math.min(bytes.length, length);
        System.arraycopy(bytes, bytes.length - copy, result, length - copy, copy);
        return result;
    }

    private static byte[] compressed(ECPublicKey key) {
        int length = coordinateLength(key.getParams());
        byte[] result = new byte[1 + length];
        result[0] = (byte) (key.getW().getAffineY().testBit(0) ? 0x03 : 0x02);
        System.arraycopy(unsigned(key.getW().getAffineX(), length), 0, result, 1, length);
        return result;
    }

    private static byte[] uncompressed(ECPoint point, int length) {
        byte[] result = new byte[1 + 2 * length];
        result[0] = 0x04;
        System.arraycopy(unsigned(point.getAffineX(), length), 0, result, 1, length);
        System.arraycopy(unsigned(point.getAffineY(), length), 0, result, 1 + length, length);
        return result;
    }

    // For curves with p = 3 (mod 4), which includes P-256 and P-384.
    private static ECPoint decompress(byte[] point, ECParameterSpec params) {
        BigInteger p = ((ECFieldFp) params.getCurve().getField()).getP();
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, point.length));
        BigInteger rhs = x.pow(3).add(params.getCurve().getA().multiply(x)).add(params.getCurve().getB()).mod(p);
        BigInteger y = rhs.modPow(p.add(BigInteger.ONE).shiftRight(2), p);
        assertEquals(rhs, y.pow(2).mod(p), "the ephemeral key is not on the curve");
        if (y.testBit(0) != (point[0] == 0x03)) {
            y = p.subtract(y);
        }
        return new ECPoint(x, y);
    }

    private static byte[] hexToBytes(String hex) {
        byte[] result = new byte[hex.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        }
        return result;
    }

    private static byte[] aesKey(KeyPair appKey, byte[] ephemeralCompressed, String spkiPrefix) throws Exception {
        ECParameterSpec params = ((ECPublicKey) appKey.getPublic()).getParams();
        ECPoint ephemeralPoint = decompress(ephemeralCompressed, params);
        PublicKey ephemeral = KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(ephemeralPoint, params));

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(appKey.getPrivate());
        agreement.doPhase(ephemeral, true);

        ByteArrayOutputStream kdfInput = new ByteArrayOutputStream();
        kdfInput.write(agreement.generateSecret());
        kdfInput.write(new byte[] {0, 0, 0, 1});
        kdfInput.write(hexToBytes(spkiPrefix));
        kdfInput.write(uncompressed(ephemeralPoint, coordinateLength(params)));
        return MessageDigest.getInstance("SHA-256").digest(kdfInput.toByteArray());
    }

    private static byte[] openGcm(byte[] key, byte[] iv, byte[] payload, byte[] aad) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        cipher.updateAAD(aad);
        return cipher.doFinal(payload);
    }

    private static String encrypt(EcdhCurve curve, KeyPair appKey, DataHeader header, String value) throws Exception {
        EncryptionService service = EncryptionServiceFactory.build(curve);
        String base64AppKey = Base64.getEncoder().encodeToString(compressed((ECPublicKey) appKey.getPublic()));
        PublicKey teamKey = service.getEllipticCurvePublicKeyFrom(base64AppKey);
        GeneratedSharedKey shared = service.generateSharedKeyBasedOn(teamKey);
        return service.encryptData(header, shared.GeneratedEcdhKey, value.getBytes(StandardCharsets.UTF_8), shared.SharedKey, teamKey);
    }

    // Decrypts a P-384 value: the payload starts with metadata, and the AAD is the v2 AAD.
    private static String decryptP384(KeyPair appKey, String encrypted, int dataTypeNumber) throws Exception {
        String[] parts = encrypted.split(":");
        int offset = parts.length - 4;
        // TODO(P-384): "TODOP384" and the AAD version number 2 are placeholders. Keep them the same as in the SDK.
        assertEquals("TODOP384", parts[1]);
        byte[] iv = Base64.getDecoder().decode(parts[offset]);
        byte[] ephemeral = Base64.getDecoder().decode(parts[offset + 1]);
        byte[] payload = Base64.getDecoder().decode(parts[offset + 2]);

        ByteArrayOutputStream aad = new ByteArrayOutputStream();
        aad.write((dataTypeNumber << 4) | 2);
        aad.write(ephemeral);
        aad.write(compressed((ECPublicKey) appKey.getPublic()));

        byte[] plaintext = openGcm(aesKey(appKey, ephemeral, P384_EXPLICIT_SPKI_PREFIX), iv, payload, aad.toByteArray());
        int metadataLength = ByteBuffer.wrap(plaintext, 0, 2).order(ByteOrder.LITTLE_ENDIAN).getShort();
        // A map with 2 items, and "eo" => 11 (the Java SDK) first.
        assertArrayEquals(new byte[] {(byte) 0x82, (byte) 0xA2, 'e', 'o', 11}, Arrays.copyOfRange(plaintext, 2, 7));
        return new String(plaintext, 2 + metadataLength, plaintext.length - 2 - metadataLength, StandardCharsets.UTF_8);
    }

    @Test
    void theDefaultCurveIsP384() {
        assertEquals(EcdhCurve.SECP384R1, EcdhCurve.DEFAULT);
    }

    @Test
    void encryptsStringsWithP384() throws Exception {
        KeyPair appKey = generateAppKey("secp384r1");
        String encrypted = encrypt(EcdhCurve.SECP384R1, appKey, DataHeader.String, "Big Secret");
        assertEquals(6, encrypted.split(":").length);
        assertEquals("Big Secret", decryptP384(appKey, encrypted, 0));
    }

    @Test
    void encryptsNumbersWithP384() throws Exception {
        KeyPair appKey = generateAppKey("secp384r1");
        String encrypted = encrypt(EcdhCurve.SECP384R1, appKey, DataHeader.Number, "123");
        assertTrue(encrypted.startsWith("ev:TODOP384:number:"));
        assertEquals("123", decryptP384(appKey, encrypted, 1));
    }

    @Test
    void encryptsWithP256AsBefore() throws Exception {
        KeyPair appKey = generateAppKey("secp256r1");
        String encrypted = encrypt(EcdhCurve.SECP256R1, appKey, DataHeader.String, "Big Secret");
        String[] parts = encrypted.split(":");
        assertEquals("Tk9D", parts[1]);
        byte[] ephemeral = Base64.getDecoder().decode(parts[3]);
        byte[] plaintext = openGcm(
            aesKey(appKey, ephemeral, P256_EXPLICIT_SPKI_PREFIX),
            Base64.getDecoder().decode(parts[2]),
            Base64.getDecoder().decode(parts[4]),
            compressed((ECPublicKey) appKey.getPublic())
        );
        assertEquals("Big Secret", new String(plaintext, StandardCharsets.UTF_8));
    }

    private static class TestService extends EvervaultService {
        void setup(IProvideCagePublicKeyFromHttpApi keys, EcdhCurve curve) throws EvervaultException {
            EncryptionService service = EncryptionServiceFactory.build(curve);
            this.setupCircuitBreaker(new IProvideCircuitBreaker() {
                @Override
                public <TReturn> TReturn execute(int methodIdentifier, IExecute<TReturn> executable) throws NotPossibleToHandleDataTypeException, HttpFailureException, IOException, InterruptedException {
                    return executable.execute();
                }
            });
            this.setupKeyProviders(keys, service, service, mock(IProvideTime.class), curve);
        }
    }

    @Test
    void failsWhenTheAppHasNoKeyForTheCurve() throws Exception {
        CagePublicKey keys = new CagePublicKey();
        keys.teamUuid = "team_uuid";
        keys.ecdhP256Key = Base64.getEncoder().encodeToString(compressed((ECPublicKey) generateAppKey("secp256r1").getPublic()));
        IProvideCagePublicKeyFromHttpApi provider = mock(IProvideCagePublicKeyFromHttpApi.class);
        when(provider.getCagePublicKeyFromEndpoint(org.mockito.ArgumentMatchers.anyString())).thenReturn(keys);

        EvervaultException error = assertThrows(EvervaultException.class, () -> new TestService().setup(provider, EcdhCurve.SECP384R1));
        assertInstanceOf(MissingCurveKeyException.class, error.getNestedException());
        assertTrue(error.getMessage().contains("do not include a P-384 key"));
    }

    @Test
    void usesTheP384KeyFromTheKeysResponse() throws Exception {
        CagePublicKey keys = new CagePublicKey();
        keys.teamUuid = "team_uuid";
        keys.ecdhP384Key = Base64.getEncoder().encodeToString(compressed((ECPublicKey) generateAppKey("secp384r1").getPublic()));
        IProvideCagePublicKeyFromHttpApi provider = mock(IProvideCagePublicKeyFromHttpApi.class);
        when(provider.getCagePublicKeyFromEndpoint(org.mockito.ArgumentMatchers.anyString())).thenReturn(keys);

        assertDoesNotThrow(() -> new TestService().setup(provider, EcdhCurve.SECP384R1));
    }
}
