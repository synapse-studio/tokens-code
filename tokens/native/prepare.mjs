// Run only in a clean, disposable checkout. Protect every touch point against upstream drift.
import * as NodeFS from "node:fs";
import * as NodePath from "node:path";
import * as NodeURL from "node:url";
const here = NodePath.dirname(NodeURL.fileURLToPath(import.meta.url));
const dir = NodePath.resolve(here, "../../apps/mobile");
const read = (file) => NodeFS.readFileSync(file, "utf8").replaceAll("\r\n", "\n");
const save = (file, value) => NodeFS.writeFileSync(file, value);
const patch = (file, pattern, replacement) => {
  const before = read(file);
  const after = before.replace(pattern, replacement);
  if (before === after) throw Error("Review upstream change in " + file);
  save(file, after);
};
const version = read(NodePath.join(here, "VERSION")).trim();
if (!/^0\.\d{1,3}\.\d{1,3}$/.test(version)) throw Error("Invalid mobile version");
const [, minor, build] = version.split(".").map(Number);
process.chdir(dir);
if (NodeFS.existsSync("android") || NodeFS.existsSync("workspace.ts"))
  throw Error("Use a fresh checkout.");
const moduleDir = "modules/tokens-session";
const java = moduleDir + "/android/src/main/java/studio/synapse/tokenscode";
NodeFS.mkdirSync(java, { recursive: true });
save(
  moduleDir + "/android/build.gradle",
  [
    "plugins {",
    "  id 'com.android.library'",
    "  id 'expo-module-gradle-plugin'",
    "}",
    "group = 'studio.synapse.tokens'",
    "version = '" + version + "'",
    "android { namespace 'studio.synapse.tokenscode.session' }",
  ].join("\n"),
);
save(
  moduleDir + "/expo-module.config.json",
  JSON.stringify({
    platforms: ["android"],
    android: { modules: ["studio.synapse.tokenscode.TokensSessionModule"] },
  }),
);
NodeFS.copyFileSync(NodePath.join(here, "../android/src/Account.java"), java + "/Account.java");
NodeFS.copyFileSync(
  NodePath.join(here, "TokensSessionModule.kt"),
  java + "/TokensSessionModule.kt",
);
NodeFS.copyFileSync(NodePath.join(here, "../icon.png"), "assets/tokens.png");
patch(
  "app.config.ts",
  /export default config;/,
  [
    'const icon = "./assets/tokens.png";',
    "const plugins = (config.plugins ?? []).filter((p) => {",
    " const key = Array.isArray(p) ? p[0] : p;",
    ' return !["@clerk/expo","./plugins/withWidgetLogoAsset.cjs"].includes(String(key));',
    "}).map((p) => {",
    " if (!Array.isArray(p)) return p;",
    ' if (p[0] === "expo-build-properties") p[1].android.minSdkVersion = 28;',
    ' if (p[0] === "expo-notifications") p[1].icon = icon;',
    ' if (p[0] === "expo-quick-actions") p[1].androidIcons.shortcut_icon = {foregroundImage: icon,backgroundColor:"#0b1718"};',
    ' if (p[0] === "expo-splash-screen") p[1] = {backgroundColor:"#0b1718",image:icon,imageWidth:96};',
    " return p;",
    "});",
    "export default {",
    ' ...config, name:"Tokens Code",slug:"tokens-code",scheme:"tokenscode",',
    ' platforms:["android"], version:"' + version + '", icon, plugins,',
    ' ios:{bundleIdentifier:"studio.synapse.tokenscode"},owner:undefined,runtimeVersion:undefined,updates:{enabled:false},',
    ' android:{...config.android,package:"studio.synapse.tokenscode",versionCode:' +
      (1000000 + minor * 1000 + build) +
      ",",
    " allowBackup:false,googleServicesFile:undefined,intentFilters:[],",
    ' adaptiveIcon:{foregroundImage:icon,backgroundColor:"#0b1718"}},',
    " extra:" + read(NodePath.join(here, "extra.json")).trim() + ",",
    "};",
  ].join("\n"),
);
patch("plugins/withAndroidNetworkSecurityConfig.cjs", / *<certificates src="user" \/>\n/, "");
patch(
  "src/components/CompactBrandTitle.tsx",
  'WORDMARK_SUFFIX = "Code"',
  'WORDMARK_SUFFIX = "Tokens"',
);
patch(
  "src/components/T3Wordmark.tsx",
  /d="M33\.[^"]+"/,
  'd="M21 39 L0 60 L21 81 L29 73 L16 60 L29 47 Z M46 39 L67 60 L46 81 L38 73 L51 60 L38 47 Z"',
);
patch("src/components/T3Wordmark.tsx", "15.5309 37 94.3941 56.96", "0 38 67 44");
patch("src/components/T3Wordmark.tsx", 'accessibilityLabel="T3"', 'accessibilityLabel="Tokens"');
save(
  "src/components/brandAssets.ts",
  'export const T3_CODE_BRAND_MARK_SOURCE = require("../../assets/tokens.png");\n',
);
for (const file of ["assets/welcome-motion/mark.png", "assets/welcome-motion/light/mark.png"])
  NodeFS.copyFileSync("assets/tokens.png", file);
patch(
  "src/features/settings/SettingsRouteScreen.tsx",
  /(function LocalSettingsRouteScreen\(\) \{[\s\S]+?connections=\{\[)/,
  '$1\n        { id:"account",icon:"person.crop.circle",label:"Аккаунт Tokens",onPress:openAccount },',
);
patch(
  "src/features/layout/account-presentation.android.tsx",
  'rootNavigationRef.navigate("SettingsAuth");',
  'require("react-native").DeviceEventEmitter.emit("tokens:profile");',
);
patch(
  "src/features/app-store/storeUpdate.ts",
  /export function installStoreUpdateChecks\(\)[\s\S]*$/,
  'export function installStoreUpdateChecks() { return () => {}; }\nexport function openStorePage() { void tryOpenExternalUrl("https://github.com/synapse-studio/tokens-code/releases"); }\n',
);
patch(
  "src/features/cloud/CloudAuthProvider.tsx",
  /^[\s\S]+$/,
  'import type {ReactNode} from "react";\nexport function CloudAuthProvider(props: { children:ReactNode }) { return props.children; }\n',
);
patch(
  "src/features/cloud/publicConfig.ts",
  /export function hasCloudPublicConfig\(\): boolean \{[^}]*\}/,
  "export function hasCloudPublicConfig(): boolean { return false; }",
);
patch("src/features/connection/pairing.ts", '  "t3code:",', '  "tokenscode:",\n  "t3code:",');
for (const base of ["src", "modules", "plugins"]) {
  for (const file of NodeFS.readdirSync(base, { recursive: true })) {
    if (
      !/\.(?:tsx?|kt|cjs|json)$/.test(file) ||
      file.includes("node_modules") ||
      file.includes(".test.")
    )
      continue;
    const name = NodePath.join(base, file);
    if (!NodeFS.statSync(name).isFile()) continue;
    const current = read(name);
    const next = current
      .replaceAll("T3 Code", "Tokens Code")
      .replaceAll("com.t3tools.t3code.", "studio.synapse.tokenscode.");
    if (current !== next) save(name, next);
  }
}
patch("index.ts", "registerRootComponent(LaunchRoot);", "export default LaunchRoot;");
NodeFS.renameSync("index.ts", "workspace.ts");
NodeFS.copyFileSync(NodePath.join(here, "Access.tsx.in"), "Tokens.tsx");
save(
  "index.ts",
  'import {registerRootComponent} from "expo";\nimport Tokens from "./Tokens";\nregisterRootComponent(Tokens);\n',
);
console.log("Prepared native Android", version);
