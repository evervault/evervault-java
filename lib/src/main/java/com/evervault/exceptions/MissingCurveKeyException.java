package com.evervault.exceptions;

/**
 * The app's keys do not include a key for the configured curve. The SDK does not fall back to another curve.
 */
public class MissingCurveKeyException extends Exception {
    public MissingCurveKeyException(String curveName) {
        super(String.format(
            "The app's keys do not include a %s key. To encrypt with another curve, pass it to the Evervault constructor.",
            curveName
        ));
    }
}
