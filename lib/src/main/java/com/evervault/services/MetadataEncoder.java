package com.evervault.services;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import com.google.common.primitives.Bytes;

/**
 * Encodes the metadata of an encrypted value as a MessagePack map: the encryption origin (`eo`) and the encryption
 * timestamp (`et`). The Java SDK does not support data roles, so the map never has a `dr` entry.
 */
public final class MetadataEncoder {
    // The encryption origin of the Java SDK (EncryptionOrigin::SdkJava in the backend).
    static final int ENCRYPTION_ORIGIN_JAVA_SDK = 11;

    private MetadataEncoder() {
    }

    public static byte[] encode(long encryptionTimestampSeconds) {
        ByteBuffer buffer = ByteBuffer.allocate(1 + 3 + 1 + 3 + 5).order(ByteOrder.BIG_ENDIAN);
        // A fixed map with 2 items.
        buffer.put((byte) 0x82);
        // "eo" (a fixed string of length 2), then the encryption origin as a positive fixint.
        buffer.put((byte) 0xA2).put("eo".getBytes(StandardCharsets.US_ASCII));
        buffer.put((byte) ENCRYPTION_ORIGIN_JAVA_SDK);
        // "et" (a fixed string of length 2), then the timestamp as a uint 32.
        buffer.put((byte) 0xA2).put("et".getBytes(StandardCharsets.US_ASCII));
        buffer.put((byte) 0xCE).putInt((int) encryptionTimestampSeconds);
        return buffer.array();
    }

    // Prepends the length of the metadata as a 16-bit little-endian integer.
    public static byte[] withOffset(byte[] metadata) {
        byte[] offset = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) metadata.length).array();
        return Bytes.concat(offset, metadata);
    }
}
