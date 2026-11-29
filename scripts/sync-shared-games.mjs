import { cp, mkdir } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const source = path.join(root, "shared/games");
for (const target of [
  path.join(root, "public/games"),
  path.join(root, "app/src/main/assets/games"),
]) {
  await mkdir(target, { recursive: true });
  for (const name of ["ludo.html", "chess.html", "carrom.html", "pool.html", "bagh_chal.html"]) {
    await cp(path.join(source, name), path.join(target, name));
  }
}
console.log("Shared game sources synchronized to Web and Android.");
