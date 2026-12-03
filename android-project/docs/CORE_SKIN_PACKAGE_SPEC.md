# HILM Core Skin Package Specification (`.hskin` v1)

This specification defines the external package format for commercial and community skins of the **HILM Core**. Skins following this format are developed, signed/verified, and distributed completely outside the HILM launcher source code and APK.

---

## 1. Container Format

- **File extension**: `.hskin` (standard DEFLATE/STORED ZIP archive; `.zip` is also accepted when manually imported).
- **Encoding**: UTF-8 filenames and JSON payloads.
- **Safety Limits (enforced by `CoreSkinPackageValidator`)**:
  - Maximum archive entries: `32`
  - Maximum uncompressed total package size: `16 MB` (`16 * 1024 * 1024` bytes)
  - Maximum `manifest.json` size: `256 KB`
  - Maximum single asset file size: `4 MB`
  - Allowed paths & extensions:
    - `manifest.json` (required at archive root)
    - `preview/*.png`, `preview/*.webp`
    - `assets/*.png`, `assets/*.webp`
  - Path traversal (`..`, leading `/`, backslashes, symlinks) is strictly rejected (Zip-Slip protection).
  - Image dimensions must be between `1x1` and `2048x2048` px (decoded assets are automatically downsampled to max `512px` edge in runtime cache).

---

## 2. Directory Layout

```text
my_skin_package.hskin
├── manifest.json
├── preview/
│   └── cover.png              (recommended 512x512 RGBA PNG)
└── assets/
    ├── body_texture.png       (optional, recommended 512x512 RGBA PNG)
    ├── emissive_core.png      (optional, recommended 512x512 RGBA PNG)
    └── specular_mask.png      (optional, recommended 512x512 RGBA PNG)
```

---

## 3. `manifest.json` Schema (v1)

```json
{
  "schemaVersion": 1,
  "skinId": "reator_solar",
  "name": "REATOR SOLAR",
  "description": "Concise description of the skin.",
  "localizedNames": {
    "pt": "REATOR SOLAR",
    "en": "SOLAR REACTOR",
    "es": "REACTOR SOLAR"
  },
  "localizedDescriptions": {
    "pt": "Descrição em português.",
    "en": "Description in English.",
    "es": "Descripción en español."
  },
  "author": "Studio Name",
  "version": "1.0.0",
  "versionCode": 1,
  "compatibility": {
    "minHilmVersionCode": 1,
    "maxHilmVersionCode": null,
    "minApiLevel": 23,
    "geometryType": "sphere_v1"
  },
  "commerce": {
    "tier": "commercial",
    "sku": "hilm_core_skin_reator_solar",
    "priceLabel": "R$ 9,90",
    "distributionChannel": "catalog"
  },
  "preview": {
    "coverImage": "preview/cover.png"
  },
  "integrity": {
    "algorithm": "SHA-256",
    "files": {
      "preview/cover.png": "<64-char lowercase hex sha256>",
      "assets/body_texture.png": "<64-char lowercase hex sha256>",
      "assets/emissive_core.png": "<64-char lowercase hex sha256>"
    }
  },
  "visual": {
    "allowsHudHarmonize": true,
    "material": {
      "finish": "metallic_titanium",
      "bodyTexture": "assets/body_texture.png",
      "emissiveMap": "assets/emissive_core.png",
      "specularMask": null,
      "bodyTextureAlpha": 0.56,
      "metalBaseDark": "#11151D",
      "metalBaseLight": "#3A4454",
      "rimHighlight": "#FDE68A",
      "rimWidthRatio": 0.052
    },
    "colors": {
      "primary": "#F59E0B",
      "secondary": "#FDE047",
      "coreTint": "#FFFBEB",
      "aura": "#F59E0B",
      "specular": "#FEF3C7"
    },
    "lighting": {
      "glowIntensity": 1.15,
      "auraRadiusRatio": 1.28,
      "breathPeriodMs": 3600,
      "breathScaleAmp": 0.040,
      "specularSweepSpeed": 0.62,
      "specularIntensity": 0.85,
      "innerEnergyIntensity": 0.94,
      "innerRingCount": 3,
      "innerRingRotationSpeed": 0.68
    },
    "orbs": [
      {
        "periodMs": 4800,
        "basePhase": 0.40,
        "semiMajorRatio": 0.252,
        "eccentricity": 0.12,
        "argPeriapsisRad": 1.10,
        "inclinationDeg": 61.5,
        "yawDeg": 9.9,
        "rollDeg": -28.0,
        "coreColor": "#FFFDF2",
        "midColor": "#FBBF24",
        "edgeColor": "#B45309",
        "haloColor": "#B8F59E0B",
        "trailColor": "#F59E0B",
        "trailCoreColor": "#FEF08A",
        "trailThicknessScale": 0.62,
        "trailAlphaScale": 1.10,
        "plasmaStyle": true
      }
    ],
    "particles": {
      "enabled": true,
      "count": 14,
      "primaryColor": "#FDE047",
      "secondaryColor": "#FB923C",
      "speedScale": 1.12,
      "minRadiusDp": 0.9,
      "maxRadiusDp": 2.0,
      "orbitDriftScale": 1.15,
      "alphaScale": 0.72
    },
    "telemetry": {
      "batteryChargingColor": "#FDE047",
      "batteryLowColor": "#FB7185",
      "pillBgColor": "#EB120E08",
      "pillStrokeColor": "#F59E0B",
      "pillDotColor": "#FDE047",
      "pillTextColor": "#FFFBEB"
    }
  }
}
```

---

## 4. Field Rules

- `skinId`: required, matches `^[a-z0-9_-]{3,48}$`. Must not be `"auto_theme"` or `"native_maya"`.
- `compatibility.geometryType`: must be `"sphere_v1"` in v1. Packages requiring unsupported geometry versions are flagged as `INCOMPATIBLE` in the catalog.
- `visual.material.finish`: `"classic"`, `"metallic_titanium"`, `"energy_crystal"`, or `"stealth_matte"`.
- `visual.orbs`: must contain exactly **3** orbital descriptors (indices 0, 1, 2) preserving Kepler 3D orbital dynamics.
- `integrity.files`: must include valid lowercase SHA-256 digests (`64` hex chars) for `preview.coverImage` and every declared `bodyTexture`, `emissiveMap`, and `specularMask`. Any mismatch aborts extraction.

---

## 5. Theme & HUD Behavior

- Applying a commercial skin affects **Default**, **Íris Lumen**, and **Maya** themes.
- **Luna theme exception**: In `luna_entre_luz_e_sombra`, HILM preserves the exclusive 42dp orbital sphere in the top-right corner and does **not** apply commercial skins.
- **HUD Harmonizer**: When `visual.allowsHudHarmonize` is `true` and the user chooses *"Harmonizar com HUD"*, the launcher's HUD Builder primary/secondary accent palette adapts the skin's glow, rim, orbs, particles, and telemetry while retaining original material textures and geometry.
