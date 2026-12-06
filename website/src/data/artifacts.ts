export interface ArtifactInfo {
  id: 'android' | 'windows';
  platformLabel: string;
  fileTypeBadge: string;
  title: string;
  version: string;
  requirements: string;
  primaryHref: string;
  primaryDownloadName: string;
  primaryLabel: string;
  sizeBytesLabel: string;
  sizeShort: string;
  sha256: string;
  secondaryHref?: string;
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
export const RELEASES_URL = 'https://github.com/Watson-69/GRIDROP/releases';

export const ARTIFACTS: ArtifactInfo[] = [
  {
    id: 'android',
    platformLabel: 'Android',
    fileTypeBadge: 'APK',
    title: 'Download for Android',
    version: '1.0.0 (versionCode 1)',
    requirements: 'Android 8.0 or later (minSdk 26)',
    primaryHref: '../ANDROIDBUILD/gripdrop-release.apk',
    primaryDownloadName: 'GripDrop-1.0.0-android.apk',
    primaryLabel: 'Download for Android',
    sizeBytesLabel: '65,022,402 bytes (62.0 MB)',
    sizeShort: '62.0 MB',
    sha256: '466C181B8F6F6017A14E3A347304B77B1C9007FF75D1437156E2A8F117602C1F',
    secondaryHref: '../ANDROIDBUILD/gripdrop-debug.apk',
    secondaryDownloadName: 'GripDrop-1.0.0-android-debug.apk',
    secondaryLabel: 'Debug APK build (72.4 MB)',
    secondaryExternal: false,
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
    primaryHref: '../GRIDROPwindows/GripDrop.exe',
    primaryDownloadName: 'GripDrop-1.0.0-win-x64.exe',
    primaryLabel: 'Download for Windows',
    sizeBytesLabel: '72,833,804 bytes (69.5 MB)',
    sizeShort: '69.5 MB',
    sha256: '5B089C341743E35F59600F1FB11BC086789FB4C2D84C7E08918D0C484477F7A6',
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
