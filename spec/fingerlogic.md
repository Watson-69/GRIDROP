# GripDrop Finger Logic & Geometry Specification

## 1. Landmark Topology (MediaPipe Hands 21)
MediaPipe HandLandmarker extracts 21 3D landmarks $(x, y, z)$ normalized to $[0.0, 1.0]$:

```
          8 (Index Tip)    12 (Middle Tip)   16 (Ring Tip)   20 (Pinky Tip)
             |                 |                 |                |
          7 (Index DIP)    11 (Middle DIP)   15 (Ring DIP)   19 (Pinky DIP)
             |                 |                 |                |
          6 (Index PIP)    10 (Middle PIP)   14 (Ring PIP)   18 (Pinky PIP)
             |                 |                 |                |
  4 (Tip) 5 (Index MCP)    9 (Middle MCP)   13 (Ring MCP)   17 (Pinky MCP)
    |        \                 |                 /                /
 3 (IP)       \----------------+----------------/----------------/
    |                          |
 2 (MCP)                    0 (Wrist)
    |
 1 (CMC)
```

---

## 2. Geometric Definitions

### A. Distance Metric
Given two 3D landmarks $A = (x_a, y_a, z_a)$ and $B = (x_b, y_b, z_b)$:
$$\text{dist}(A, B) = \sqrt{(x_a - x_b)^2 + (y_a - y_b)^2 + (z_a - z_b)^2}$$

### B. Finger Extension Formula
For the four long fingers $F \in \{\text{Index}, \text{Middle}, \text{Ring}, \text{Pinky}\}$:
- $\text{Tip}_F = \text{Landmark}[4 \times i + 4]$ for $i \in \{1, 2, 3, 4\}$.
- $\text{PIP}_F = \text{Landmark}[4 \times i + 2]$ for $i \in \{1, 2, 3, 4\}$.
- $\text{Wrist} = \text{Landmark}[0]$.

A finger is defined as **EXTENDED** if and only if its tip is strictly further from the wrist than its Proximal Interphalangeal (PIP) joint:
$$\text{isExtended}(F) \iff \text{dist}(\text{Tip}_F, \text{Wrist}) > \text{dist}(\text{PIP}_F, \text{Wrist})$$

### C. Thumb Extension Formula
The thumb possesses a distinct anatomical range of motion. Extension is measured relative to the Pinky MCP joint (Landmark 17):
$$\text{isThumbExtended} \iff \text{dist}(\text{Landmark}[4], \text{Landmark}[17]) > \text{dist}(\text{Landmark}[3], \text{Landmark}[17])$$

---

## 3. High-Level Gesture Classifications

### A. Open Palm Facing Camera
A hand pose is classified as an **OPEN_PALM** facing the camera when:
1. **All 4 Long Fingers Extended:**
   $$\text{isExtended}(\text{Index}) \land \text{isExtended}(\text{Middle}) \land \text{isExtended}(\text{Ring}) \land \text{isExtended}(\text{Pinky}) = \text{true}$$
2. **Thumb Extended:** $\text{isThumbExtended} = \text{true}$.
3. **Palm Normal Vector Points Toward Camera:**
   Define vectors from Wrist (0) to Index MCP (5) and Pinky MCP (17):
   $$\vec{u} = \text{Landmark}[5] - \text{Landmark}[0]$$
   $$\vec{v} = \text{Landmark}[17] - \text{Landmark}[0]$$
   The palm normal $\vec{n} = \vec{u} \times \vec{v}$.
   For a Right hand, $\vec{n}_z < -0.2$ (or normalized z-component facing camera). For a Left hand, the cross product is reversed: $\vec{n} = \vec{v} \times \vec{u}$ with $\vec{n}_z < -0.2$.
4. **Z-Spread Check:** The standard deviation of the z-coordinates across the 5 MCP joints $(\text{landmarks } 1, 5, 9, 13, 17)$ is $< 0.08$, confirming the palm is relatively planar and perpendicular to the optical axis.

### B. Closed Fist
A hand pose is classified as a **FIST** when:
1. **All 4 Long Fingers Curled:**
   $$\neg\text{isExtended}(\text{Index}) \land \neg\text{isExtended}(\text{Middle}) \land \neg\text{isExtended}(\text{Ring}) \land \neg\text{isExtended}(\text{Pinky}) = \text{true}$$
2. **Thumb Folded Across Palm:**
   $$\text{dist}(\text{Landmark}[4], \text{Landmark}[6]) < 0.12 \quad \lor \quad \text{dist}(\text{Landmark}[4], \text{Landmark}[10]) < 0.12$$
   (Thumb tip is in close proximity to Index PIP or Middle PIP).

---

## 4. Cursor Anchor & Smoothing
- **Anchor Point:** When in `HOLDING` state, the visual cursor anchor is defined as the centroid of the Index MCP (5), Middle MCP (9), and Wrist (0):
  $$C = \frac{\text{Landmark}[0] + \text{Landmark}[5] + \text{Landmark}[9]}{3}$$
- **LERP Smoothing:**
  $$P_{t} = P_{t-1} + \alpha \cdot (C_t - P_{t-1})$$
  where smoothing factor $\alpha = 0.25$ at 30 fps.
