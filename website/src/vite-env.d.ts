/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_ANDROID_APK_URL?: string;
  readonly VITE_ANDROID_DEBUG_APK_URL?: string;
  readonly VITE_WINDOWS_EXE_URL?: string;
  readonly VITE_RELEASES_URL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
