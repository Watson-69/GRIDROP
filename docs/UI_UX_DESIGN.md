# GripDrop UI/UX Specification: Frosted Glass & Liquid Dynamics

## 1. Design Vision & Philosophy
GripDrop's visual identity merges spatial physical materials with tactile gesture interaction. File cards are not static flat lists; they behave like physical sheets nested within layered, frosted glass containers that respond with inertia, fluid physics, and realistic depth.

---

## 2. Startup Preloader: Liquid Glass Reveal
Inspired by real-time optical refraction and liquid surface physics, the application startup sequence on both Android and Windows executes a liquid glass preloader:

### Visual Sequence
1. **The Droplet (0.0s – 0.6s):**
   - A spherical liquid glass droplet drops into the center of the viewport with spring deceleration ($\zeta = 0.85$).
   - High refractive index bends the background and magnifies the central GripDrop glyph.
2. **Squircle Spread & Landing (0.6s – 1.2s):**
   - The droplet flattens and morphs from a circle into an Apple-style continuous-curvature superellipse ($n \approx 4.8$).
   - A delicate liquid ripple expands outward across the backdrop.
   - Double-bevel rim lighting and chromatic dispersion (spectral split into cyan, amber, and violet wavelengths) accentuate the contour edges.
3. **Light Sheen & Glide (1.2s – 1.8s):**
   - A soft specular band of light sweeps diagonally across the frosted face ($45^\circ$).
   - The GripDrop emblem glides out of magnification into its sharp resting position.
4. **Dissolve to Interface (1.8s – 2.2s):**
   - The glass slab gently dissolves its refraction while the container eases smoothly into the main GripDrop workspace.

---

## 3. File Tray & Storage: Glass Folder Cards
Inspired by the multi-layered glass folder architecture, the file tray (`TRAY_OPEN` state) is rendered in three spatial z-axis layers:

```
[Layer 1: Back Panel]    Generative liquid noise art (aurora, ember, glacier, verdant)
         |
[Layer 2: File Sheets]   File cards tucked into the pocket, fanning upwards on interaction
         |
[Layer 3: Front Glass]   Frosted glass panel with backdrop blur, specular highlight, and 4x4 label
```

### Layer Mechanics
1. **Layer 1: The Back Artwork Panel:**
   - Shaded with a domain-warped noise field resembling flowing liquid ink or long-exposure light streaks.
   - Responds with subtle parallax tilt to device gyroscope (Android) or mouse cursor movement (Windows).
2. **Layer 2: The Nested File Sheets:**
   - Files sit inside the glass pocket. In `IDLE`, only the top tabs and file names peek over the front glass rim.
   - In `TRAY_OPEN` (triggered by open palm or click), the files rise out of the pocket and fan outward along an arc:
     $$\text{slot}(i) = \frac{2i}{N - 1} - 1 \quad (-1.0 \le \text{slot} \le 1.0)$$
     $$\Delta x = \text{slot} \times 40\text{px}, \quad \Delta y = -96\text{px}, \quad \theta = \text{slot} \times 5.0^\circ$$
   - Each card displays filename, MIME badge, file size, and thumbnail artwork.
3. **Layer 3: The Frosted Front Glass:**
   - Real-time backdrop blur (Android `RenderEffect.createBlurEffect` / Windows Acrylic).
   - Hinged along its bottom edge: leans forward toward the user by $-11^\circ$ on hover/proximity, and $-24^\circ$ when the tray is fully open.
   - Shows folder label, item count, and the quick-action button (`+` to add files, or `···` for menu).

---

## 4. Integration with Gesture Theatrics
The Glass Folder Card UI directly binds to the GripDrop gesture engine:
- **`IDLE`:** Folder rests flat at the bottom of the screen. Glass frosts the tucked files.
- **Open Palm $\rightarrow$ `TRAY_OPEN`:** The front glass hinges open, and files lift and fan smoothly into view.
- **Close Fist $\rightarrow$ `HOLDING`:** Grabbing a file card pulls it out of the folder pocket with a tactile lift animation. The card follows the hand anchor point (LERP $\alpha = 0.25$) with a soft drop shadow.
- **Move to Peer $\rightarrow$ `ARMED`:** Hovering over the peer chip activates a glowing frosted ring.
- **Open Palm $\rightarrow$ `SENDING`:** The card releases into the peer target with a spring flight curve.

---

## 5. Unified Halo-Droplet Identity & Spatial Ring Inspiration
- **Shared App Icon = Preloader Artwork:**
  - Both Android (`ic_launcher_foreground.xml` / `GripDropAppLogo`) and Windows (`Assets/GripDrop.ico` / `Controls/GripDropLogo.xaml`) share the exact **Halo-Droplet Squircle** mark: smoked obsidian glass (`#0A0E17`–`#111827`), chromatic cyan-violet-amber perimeter, tilted orbital arc (`#38BDF8`–`#A855F7`), and glowing central liquid droplet with specular crescent.
  - Both startup `LiquidGlassPreloader` views display this exact App Icon centerpiece accompanied by a rising serif `"GripDrop."` wordmark, atmospheric radial sky bloom, rolling `000%`–`100%` mechanical odometer, and `"Replay ↺"` trigger in the header.
- **Halo Ring Spatial Tray (`GlassFolderCards`):**
  - Open pocket cards orbit in perspective along a curved horizontal ring with z-index depth scaling, slow idle turn, and horizontal drag/swipe-to-spin with velocity inertia while keeping click selection, file drop, and gesture bindings active.
- **Editorial Telemetry Bar:**
  - Displays accented inline copy (`directly`, `encrypted`) alongside live transfer metrics (`4 STREAMS`, `512K CHUNK SIZE`, `COMPLETED` transfer count).

---

## 6. Overcut-Inspired Design System, Layouts & Registration-Cut Icon Spec
- **Design Tokens (`OvercutThemeMode` / WPF Dynamic Brushes):**
  - **Graphite (Default Dark):** Background `#111112`, Surface `#18181A`, Elevated `#222226`, Foreground `#E8E4DC`, Border `#2C2C30`, Signal Accent `#0032FF`.
  - **Bone Ink (Minimalist Light):** Background `#E8E4DC`, Surface `#DFDBD2`, Elevated `#D5D0C5`, Foreground `#111112`, Border `#B5AFA3`, Signal Accent `#0032FF`.
  - **Signal Blue (Electric Cobalt):** Background `#0032FF`, Surface `#0029D6`, Elevated `#0021B0`, Foreground `#E8E4DC`, Border `#3B66FF`, Ink Accent `#111112`.
  - **Typography & Radii:** Clean geometric Sans-Serif headings with tight tracking (`-0.8sp`), uppercase Monospace metrics/meta labels, `3px` structural divider rules, `12px` Bento container radius, and `8px` button/input radius.
- **Desktop / Laptop Workspace (`MainWindow.xaml`):**
  - Left collapsible navigation sidebar (`232px` expanded / `70px` collapsed via `Ctrl+B`), 3-dot live theme switcher, keyboard shortcuts (`Ctrl+1..6`, `Ctrl+O`, `Ctrl+R`), and 2-column Bento grid workspaces for Desk, Host, Join, and Settings.
- **Mobile Workspace (`MainActivity.kt`):**
  - Compact top bar featuring `GRIPDROP®`, 3-dot live theme switcher (`>=36–44dp` targets), Replay button, and Settings gear; thumb-friendly 5-item bottom navigation (`Desk`, `Host`, `Join`, `Transfer`, `History`) with single-line labels and `>=48dp` primary action controls.
- **App Icon SVG Specification (`docs/assets/gripdrop-icon.svg`):**
  - `1024×1024` vector canvas on `#111112` obsidian chassis: N/E/S/W registration crosshairs (`#E8E4DC`), Signal Blue halo ring (`#0032FF`), central geometric droplet sliced by a 45° diagonal cut-twice line + signal center dot (`#0032FF`), well-padded within the safe zone for scaling from `1024px` dock icon down to `16px` taskbar/badge icons.
