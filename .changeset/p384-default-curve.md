---
"evervault-java": major
---

Encrypt with P-384 (`EcdhCurve.SECP384R1`) by default. Before, the default curve was `EcdhCurve.SECP256K1`. P-384 values include metadata and use a different version segment, and their ephemeral key is 22 characters longer (66 base64 characters, not 44). To keep the earlier output, pass the curve: `new Evervault(appId, apiKey, EcdhCurve.SECP256K1)`. Values that you encrypted before still decrypt. The constructor now throws `EvervaultException` (with a nested `MissingCurveKeyException`) when the app's keys do not include a key for the curve. `DEREncoder` and `ASN1Encoder` now take `CurveConstants`, the new base class of `Secp256r1Constants`.
