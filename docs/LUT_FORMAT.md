# `.cube` 3D LUT Format in Bindas Cam

Bindas Cam supports standard **Adobe / Iridas `.cube` 3D LUT** files (`LUT_3D_SIZE` from `2` to `65`, commonly `17` or `33`).

## Supported Directives
- `TITLE "Look Name"`
- `LUT_3D_SIZE N`
- `DOMAIN_MIN r g b` (defaults to `0.0 0.0 0.0`)
- `DOMAIN_MAX r g b` (defaults to `1.0 1.0 1.0`)
- Comments starting with `#`

## Data Order
RGB triplets (`r g b` floats in `[0.0, 1.0]`) ordered with **Red varying fastest**, then **Green**, then **Blue**, totaling `N × N × N` lines.

## Importing & Exporting
- **Import**: Open **Studio Color Grading** (top bar tune icon) → **Import .cube LUT** → pick any `.cube` file from device storage.
- **Export**: Tap **Export .cube** to bake your current Bindas Cam grade into a portable 17³ `.cube` LUT saved in `Documents/LUTs/`.
