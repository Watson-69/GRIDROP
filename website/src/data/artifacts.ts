export interface ArtifactInfo {
  id: 'android' | 'windows';
  platformLabel: string;
  fileTypeBadge: string;
  title: string;
  version: string;
  requirements: string;
  primaryHref: string;
  hostedFallbackHref: string;
  primaryDownloadName: string;
  primaryLabel: string;
  sizeBytesLabel: string;
  sizeShort: string;
  sha256: string;
  secondaryHref?: string;
  secondaryHostedFallbackHref?: string;
  secondaryDownloadName?: string;
  secondaryLabel?: string;
  secondaryExternal?: boolean;
  installSteps: string[];
  installSummary: string;
}

export interface FeatureItem {
  id: string;
  kicker: string;
  title: string;
  description: string;
  accentHighlight?: boolean;
}

export const REPO_URL = 'https://github.com/Watson-69/GRIDROP';
export const RELEASES_URL =
  import.meta.env.VITE_RELEASES_URL?.trim() || `${REPO_URL}/releases`;

export function isExternalHref(href: string): boolean {
  return /^https?:\/\//i.test(href);
}

const androidPrimaryHref =
  import.meta.env.VITE_ANDROID_APK_URL?.trim() || '../ANDROIDBUILD/gripdrop-release.apk';
const androidSecondaryHref =
  import.meta.env.VITE_ANDROID_DEBUG_APK_URL?.trim() || '../ANDROIDBUILD/gripdrop-debug.apk';
const windowsPrimaryHref =
  import.meta.env.VITE_WINDOWS_EXE_URL?.trim() || '../GRIDROPwindows/GripDrop.exe';

const GITHUB_RAW_BASE = `${REPO_URL}/raw/main`;

export const ARTIFACTS: ArtifactInfo[] = [
  {
    id: 'android',
    platformLabel: 'Android',
    fileTypeBadge: 'APK',
    title: 'Download for Android',
    version: '1.0.0 (versionCode 1)',
    requirements: 'Android 8.0 or later (minSdk 26)',
    primaryHref: androidPrimaryHref,
    hostedFallbackHref: `${GITHUB_RAW_BASE}/ANDROIDBUILD/gripdrop-release.apk`,
    primaryDownloadName: 'GripDrop-1.0.0-android.apk',
    primaryLabel: 'Download for Android',
    sizeBytesLabel: '65,022,402 bytes (62.0 MB)',
    sizeShort: '62.0 MB',
    sha256: 'A0EAFCD94CB1DFEB803196760873C07F1EEBC9624E343978FC5DE7939A1B2A78',
    secondaryHref: androidSecondaryHref,
    secondaryHostedFallbackHref: `${GITHUB_RAW_BASE}/ANDROIDBUILD/gripdrop-debug.apk`,
    secondaryDownloadName: 'GripDrop-1.0.0-android-debug.apk',
    secondaryLabel: 'Debug APK build (72.3 MB)',
    secondaryExternal: isExternalHref(androidSecondaryHref),
    installSummary:
      'Signed with the repository development keystore (signingConfigs.debug) for direct sideloading.',
    installSteps: [
      'Open the downloaded .apk file on your Android 8.0+ phone.',
      'Allow "Install unknown apps" for your browser or file manager if prompted.',
      'Connect both devices to the same Wi-Fi network to discover peers.',
    ],
  },
  {
    id: 'windows',
    platformLabel: 'Windows',
    fileTypeBadge: 'EXE',
    title: 'Download for Windows',
    version: '1.0.0 (.NET 8 Self-Contained)',
    requirements: 'Windows 10 / 11 (64-bit)',
    primaryHref: windowsPrimaryHref,
    hostedFallbackHref: `${GITHUB_RAW_BASE}/GRIDROPwindows/GripDrop.exe`,
    primaryDownloadName: 'GripDrop-1.0.0-win-x64.exe',
    primaryLabel: 'Download for Windows',
    sizeBytesLabel: '72,833,949 bytes (69.5 MB)',
    sizeShort: '69.5 MB',
    sha256: '348FC29C496E4A9D6CA251BB7A294134E62A66F0C5D3666FE5FDD3B8FADE2B6B',
    secondaryHref: RELEASES_URL,
    secondaryLabel: 'GitHub Releases ↗',
    secondaryExternal: true,
    installSummary:
      'Standalone executable running with standard user permissions (asInvoker); no administrator rights required.',
    installSteps: [
      'Run GripDrop.exe directly—no separate .NET runtime installer is needed.',
      'When Windows Defender Firewall prompts, allow Private networks (UDP 52820 & TCP 52821).',
      'Unsigned local executables may display a Windows SmartScreen confirmation before first run.',
    ],
  },
];

export const FEATURES: FeatureItem[] = [
  {
    id: 'lan',
    kicker: '01 / DIRECT LAN',
    title: 'Direct Wi-Fi transfers with zero cloud',
    description:
      'Peers find each other on UDP 52820 and stream data directly over TCP 52821. Files move straight between devices on your network—never through external servers.',
    accentHighlight: true,
  },
  {
    id: 'pairing',
    kicker: '02 / PAIRING',
    title: 'Common Wi-Fi or instant QR Code',
    description:
      'Connect one-tap on the same Wi-Fi using a mutual Confirm-Tap prompt, or scan the host QR code / paste its gripdrop:// link (tokens expire after 10 minutes).',
  },
  {
    id: 'crypto',
    kicker: '03 / TRANSPORT & CRYPTO',
    title: '4-stream chunking & AES-256-GCM',
    description:
      'Sessions derive keys with HKDF-SHA256, encrypt 512 KB chunks across four parallel streams, support offset resume, and check full SHA-256 digests on arrival.',
  },
  {
    id: 'workspace',
    kicker: '04 / WORKSPACE',
    title: 'Familiar desk controls & optional gestures',
    description:
      'Stage multiple files with drag-and-drop or multi-file pickers, preview, open, or remove queued items, and optionally enable on-device MediaPipe hand tracking.',
  },
];
