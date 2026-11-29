import { readFile, writeFile, mkdir } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),"..");
const c=JSON.parse(await readFile(path.join(root,"shared/contract/gchat-contract.json"),"utf8"));
const js="export const GCHAT_CONTRACT = Object.freeze("+JSON.stringify(c,null,2)+");\n";
const cssVars=Object.entries(c.designTokens).map(([k,v])=>"  --"+k.replace(/[A-Z]/g,m=>"-"+m.toLowerCase())+": "+v+";").join("\n");
const css=":root {\n"+cssVars+"\n}\n";
const kotlinName=s=>s[0].toUpperCase()+s.slice(1);
const kt=(obj)=>Object.entries(obj).map(([k,v])=>"        const val "+kotlinName(k)+" = "+JSON.stringify(v)).join("\n");
const kotlin=`package com.example.shared

/** Generated from shared/contract/gchat-contract.json. Do not edit by hand. */
object GChatContract {
    const val SCHEMA_VERSION = ${c.schemaVersion}
    object Collections {
${kt(c.collections)}
    }
    object Subcollections {
${kt(c.subcollections)}
    }
    object CallStatus {
${kt(c.callStatus)}
    }
    object MessageTypes {
${kt(c.messageTypes)}
    }
    object GameTypes {
${kt(c.gameTypes)}
    }
    object Limits {
${Object.entries(c.limits).map(([k,v])=>"        const val "+kotlinName(k)+" = "+v).join("\n")}
    }
}
`;
await mkdir(path.join(root,"public"),{recursive:true});
await mkdir(path.join(root,"app/src/main/java/com/example/shared"),{recursive:true});
await writeFile(path.join(root,"public/shared-contract.js"),js);
const themesJs="export const GCHAT_ROOM_THEMES = Object.freeze("+JSON.stringify(c.roomThemes,null,2)+");\n";
await writeFile(path.join(root,"public/room-themes.js"),themesJs);
const layoutCss=Object.entries(c.layoutTokens).map(([k,v])=>"  --"+k.replace(/[A-Z]/g,m=>"-"+m.toLowerCase())+": "+v+"px;").join("\\n");
await writeFile(path.join(root,"public/design-tokens.css"),css.replace(":root {",":root {").replace("\\n}", "\\n"+layoutCss+"\\n}"));
await writeFile(path.join(root,"app/src/main/java/com/example/shared/GChatContract.kt"),kotlin);
const hexColors=Object.entries(c.designTokens).filter(([,v])=>/^#[0-9a-fA-F]{6}$/.test(v));
const designKt=`package com.example.shared\n\nimport androidx.compose.ui.graphics.Color\n\n/** Generated from shared/contract/gchat-contract.json. Do not edit by hand. */\nobject GChatDesignTokens {\n${hexColors.map(([k,v])=>`    val ${kotlinName(k)} = Color(0xFF${v.slice(1).toUpperCase()})`).join("\n")}\n}\n`;
await writeFile(path.join(root,"app/src/main/java/com/example/shared/GChatDesignTokens.kt"),designKt);
const themePaletteKeys=["bg","glow","surface","elevated","bright","text","muted","primary","secondary","mine","mineText","partner","partnerText"];
const themePalette=(name,p)=>"    val "+name+" = mapOf("+themePaletteKeys.map(k=>JSON.stringify(k)+" to Color(0xFF"+p[k].slice(1).toUpperCase()+")").join(", ")+")";
const roomThemesKt=`package com.example.shared\n\nimport androidx.compose.ui.graphics.Color\n\n/** Generated from shared/contract/gchat-contract.json. Do not edit by hand. */\nobject GChatRoomThemeTokens {\n${Object.entries(c.roomThemes).map(([name,p])=>themePalette(name,p)).join("\n")}\n}\n`;
await writeFile(path.join(root,"app/src/main/java/com/example/shared/GChatRoomThemeTokens.kt"),roomThemesKt);
const layoutKt=`package com.example.shared\\n\\nimport androidx.compose.ui.unit.dp\\n\\n/** Generated from shared/contract/gchat-contract.json. Do not edit by hand. */\\nobject GChatLayoutTokens {\\n${Object.entries(c.layoutTokens).map(([k,v])=>"    val "+kotlinName(k)+" = "+v+".dp").join("\\n")}\\n}\\n`;
await writeFile(path.join(root,"app/src/main/java/com/example/shared/GChatLayoutTokens.kt"),layoutKt);
console.log("Generated Web + Android contracts and design tokens from one source.");
