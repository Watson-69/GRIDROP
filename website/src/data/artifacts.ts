export type ThemeKey = 'graphite' | 'mist' | 'sandstone' | 'sage';

export interface ThemePreset {
  key: ThemeKey;
  label: string;
  dotColor: string;
  bg: string;
  surface: string;
  elevated: string;
  border: string;
  accent: string;
  sand: string;
  success: string;
}

export interface ArtifactInfo {
  id: 'android' | 'windows';
  platformLabel: string;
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
  installNote: string;
}

export interface FeatureItem {
  code: string;
  title: string;
  description: string;
}

export const REPO_URL = 'https://github.com/Watson-69/GRIDROP';
export const RELEASES_URL = 'https://github.com/Watson-69/GRIDROP/releases';

export const THEME_PRESETS: ThemePreset[] = [
  {
    key: 'graphite',
    label: 'Graphite',
    dotColor: '#8AB4F8',
    bg: '#14161B',
    surface: '#1B1F27',
    elevated: '#232834',
    border: '#2E3545',
    accent: '#8AB4F8',
    sand: '#E0A96D',
    success: '#94BFA7',
  },
  {
    key: 'mist',
    label: 'Mist',
    dotColor: '#88C0D0',
    bg: '#14191F',
    surface: '#1A222B',
    elevated: '#222C37',
    border: '#303D4D',
    accent: '#88C0D0',
    sand: '#E0A96D',
    success: '#94BFA7',
  },
  {
    key: 'sandstone',
    label: 'Sandstone',
    dotColor: '#E0A96D',
    bg: '#181512',
    surface: '#211C18',
    elevated: '#2B241F',
    border: '#3C332C',
    accent: '#E0A96D',
    sand: '#E0A96D',
    success: '#94BFA7',
  },
  {
    key: 'sage',
    label: 'Sage',
    dotColor: '#94BFA7',
    bg: '#131815',
    surface: '#19211D',
    elevated: '#212B26',
    border: '#2E3C35',
    accent: '#94BFA7',
    sand: '#E0A96D',
    success: '#94BFA7',
  },
];

export const ARTIFACTS: ArtifactInfo[] = [
  {
    id: 'android',
    platformLabel: 'Android • APK',
    title: 'GripDrop for Android',
    version: '1.0.0 (versionCode 1)',
    requirements: 'Android 8.0+ (minSdk 26)',
    primaryHref: '../ANDROIDBUILD/gripdrop-release.apk',
    primaryDownloadName: 'GripDrop-1.0.0-android.apk',
    primaryLabel: 'Download Android APK',
    sizeBytesLabel: '65,022,402 bytes (62.0 MB)',
    sizeShort: '62.0 MB',
    sha256: '466C181B8F6F6017A14E3A347304B77B1C9007FF75D1437156E2A8F117602C1F',
    secondaryHref: '../ANDROIDBUILD/gripdrop-debug.apk',
    secondaryDownloadName: 'GripDrop-1.0.0-android-debug.apk',
    secondaryLabel: 'Download Debug APK (72.4 MB)',
    secondaryExternal: false,
    installNote:
      'Signed for sideloading outside Google Play (signingConfigs.debug in Gradle). Allow "Install unknown apps" in Android settings if prompted.',
  },
  {
    id: 'windows',
    platformLabel: 'Windows • x64 EXE',
    title: 'GripDrop for Windows',
    version: '1.0.0 (.NET 8 Self-Contained)',
    requirements: 'Windows 10 / 11 (64-bit), runs as standard user',
    primaryHref: '../GRIDROPwindows/GripDrop.exe',
    primaryDownloadName: 'GripDrop-1.0.0-win-x64.exe',
    primaryLabel: 'Download Windows EXE',
    sizeBytesLabel: '72,833,804 bytes (69.5 MB)',
    sizeShort: '69.5 MB',
    sha256: '5B089C341743E35F59600F1FB11BC086789FB4C2D84C7E08918D0C484477F7A6',
    secondaryHref: RELEASES_URL,
    secondaryLabel: 'View GitHub Releases',
    secondaryExternal: true,
    installNote:
      'Standalone executable (asInvoker, no admin rights required). Allow Private networks in Windows Defender Firewall (UDP 52820 / TCP 52821). Unsigned local builds may trigger a Windows SmartScreen prompt.',
  },
];

export const FEATURES: FeatureItem[] = [
  {
    code: 'LAN',
    title: '100% Peer-to-Peer Over Wi-Fi',
    description:
      'Devices discover nearby peers on UDP 52820 and transfer directly on TCP 52821. Zero cloud servers, zero relays, and no sign-in accounts.',
  },
  {
    code: 'PAIR',
    title: 'Common Wi-Fi & QR Code Pairing',
    description:
      'Pair one-tap on the same Wi-Fi with mutual Confirm-Tap verification, or scan the Host QR code / paste the gripdrop:// link (10-minute TTL).',
  },
  {
    code: 'E2E',
    title: 'Encrypted & Integrity-Checked',
    description:
      'HKDF-SHA256 key derivation and AES-256-GCM encryption per 512 KB chunk across 4 parallel streams, with full SHA-256 verification before saving.',
  },
  {
    code: 'DESK',
    title: 'Clear Controls & Optional Gestures',
    description:
      'Select multiple files with static previews and Open, Reveal, Remove, and Previous/Next controls. Optional MediaPipe gestures run strictly in local RAM.',
  },
];
