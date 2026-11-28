// G Chat Web Configuration
// When deploying via GitHub Actions, set the GitHub Secret `FIREBASE_WEB_CONFIG`
// (full JSON object from Firebase Console -> Project Settings -> Your Apps -> Web App)
// and this file will be populated automatically during CI/CD deploy.
window.GCHAT_CONFIG = {
  // __FIREBASE_WEB_CONFIG_START__
  firebaseConfig: {
    apiKey: "",
    authDomain: "",
    projectId: "",
    storageBucket: "",
    messagingSenderId: "",
    appId: ""
  },
  // __FIREBASE_WEB_CONFIG_END__
  databaseId: "ai-studio-android-c6e7978b-290c-440c-88d3-2d26430be616",
  primaryAdminEmail: "koiralagopalpd@gmail.com",
  // __APK_URL_START__
  apkDownloadUrl: "",
  // __APK_URL_END__
  appVersionLabel: "G Chat Web"
};
