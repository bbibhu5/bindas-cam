# Shareable Presets (`ColorGradeConfig` JSON)

Every Bindas Cam look can be saved locally, copied to clipboard as JSON, or written automatically as a `.bindas.json` sidecar next to captured photos.

## Example Preset JSON

```json
{
  "name": "Leica Summilux",
  "exposureEv": 0.0,
  "contrast": 0.22,
  "highlights": -0.1,
  "shadows": -0.18,
  "blacks": -0.12,
  "temperature": 0.14,
  "vibrance": 0.1,
  "splitHighlightHue": 42.0,
  "splitHighlightSat": 0.18,
  "splitShadowHue": 195.0,
  "splitShadowSat": 0.16,
  "grainAmount": 0.16,
  "vignetteAmount": 0.26,
  "halationAmount": 0.2,
  "chromaticAberration": 0.06,
  "lutName": "Leica Summilux",
  "lutIntensity": 1.0
}
```

## Importing a Preset
Open **Presets** (palette icon in top bar) → paste any preset JSON into **Import Shareable Preset JSON** → tap **Import & Apply JSON**.
