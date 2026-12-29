(function () {
  "use strict";

  let esbuildReadyPromise = null;

  function ensureEsbuildInitialized() {
    if (!esbuildReadyPromise) {
      esbuildReadyPromise = window.esbuild.initialize({
        wasmURL: "https://builder.webdeck.local/esbuild.wasm",
        worker: false,
      });
    }
    return esbuildReadyPromise;
  }

  function normalizePath(p) {
    const parts = p.replace(/\\/g, "/").split("/");
    const out = [];
    for (const part of parts) {
      if (!part || part === ".") continue;
      if (part === "..") {
        if (out.length > 0) out.pop();
      } else {
        out.push(part);
      }
    }
    return out.join("/");
  }

  function dirname(p) {
    const idx = p.lastIndexOf("/");
    return idx === -1 ? "" : p.slice(0, idx);
  }

  function extname(p) {
    const base = p.slice(p.lastIndexOf("/") + 1);
    const idx = base.lastIndexOf(".");
    return idx === -1 ? "" : base.slice(idx).toLowerCase();
  }

  function stripJsonComments(str) {
    return str
      .replace(/\/\*[\s\S]*?\*\//g, "")
      .replace(/(^|[^:\\])\/\/.*$/gm, "$1")
      .replace(/,\s*([}\]])/g, "$1");
  }

  function parsePackageName(specifier) {
    if (specifier.startsWith("@")) {
      const parts = specifier.split("/");
      if (parts.length >= 2) {
        return {
          pkg: parts[0] + "/" + parts[1],
          subpath: parts.slice(2).join("/"),
        };
      }
    }
    const slash = specifier.indexOf("/");
    if (slash === -1) {
      return { pkg: specifier, subpath: "" };
    }
    return {
      pkg: specifier.slice(0, slash),
      subpath: specifier.slice(slash + 1),
    };
  }

  function cleanSemver(raw) {
    if (!raw || typeof raw !== "string") return "";
    const trimmed = raw.trim();
    if (
      trimmed === "*" ||
      trimmed === "latest" ||
      trimmed.startsWith("workspace:") ||
      trimmed.startsWith("file:") ||
      trimmed.startsWith("git")
    ) {
      return "";
    }
    const match = trimmed.match(/(\d+(?:\.\d+)?(?:\.\d+)?(?:-[0-9A-Za-z.-]+)?)/);
    return match ? match[1] : "";
  }

  function parseTsConfigAliases(fileSet, readText) {
    const aliases = { "@/": "src/" };
    for (const name of ["tsconfig.app.json", "tsconfig.json", "jsconfig.json"]) {
      if (!fileSet.has(name)) continue;
      try {
        const parsed = JSON.parse(stripJsonComments(readText(name)));
        const paths = parsed?.compilerOptions?.paths;
        if (paths && typeof paths === "object") {
          for (const [key, targets] of Object.entries(paths)) {
            if (Array.isArray(targets) && targets.length > 0 && key.endsWith("/*")) {
              const prefix = key.slice(0, -1); // e.g. "@/"
              const target = String(targets[0]).replace(/^\.\//, "").replace(/\*$/, "");
              aliases[prefix] = target;
            }
          }
        }
      } catch (_) {
        // Ignore malformed tsconfig
      }
    }
    return aliases;
  }

  function detectEntryPoint(indexHtml, fileSet) {
    if (indexHtml) {
      const scriptRegex = /<script\b[^>]*type\s*=\s*["']module["'][^>]*src\s*=\s*["']([^"']+)["'][^>]*>/gi;
      let match;
      while ((match = scriptRegex.exec(indexHtml)) !== null) {
        const src = normalizePath(match[1].replace(/^\//, "").split("?")[0]);
        if (fileSet.has(src)) return src;
      }
      const scriptRegex2 = /<script\b[^>]*src\s*=\s*["']([^"']+)["'][^>]*type\s*=\s*["']module["'][^>]*>/gi;
      while ((match = scriptRegex2.exec(indexHtml)) !== null) {
        const src = normalizePath(match[1].replace(/^\//, "").split("?")[0]);
        if (fileSet.has(src)) return src;
      }
    }

    const candidates = [
      "src/main.tsx",
      "src/main.jsx",
      "src/index.tsx",
      "src/index.jsx",
      "src/main.ts",
      "src/main.js",
      "main.tsx",
      "main.jsx",
      "index.tsx",
      "index.jsx",
    ];
    for (const c of candidates) {
      if (fileSet.has(c)) return c;
    }
    return null;
  }

  function resolveLocalFile(rawPath, importer, aliases, fileSet) {
    let candidate = rawPath;

    // Check configured path aliases (e.g. @/components/Foo -> src/components/Foo)
    for (const [prefix, replacement] of Object.entries(aliases)) {
      if (candidate.startsWith(prefix)) {
        candidate = replacement + candidate.slice(prefix.length);
        break;
      }
    }

    let basePath;
    if (candidate.startsWith("/")) {
      basePath = normalizePath(candidate.slice(1));
    } else if (candidate.startsWith("./") || candidate.startsWith("../")) {
      basePath = normalizePath((importer ? dirname(importer) + "/" : "") + candidate);
    } else if (candidate !== rawPath) {
      // Matched an alias
      basePath = normalizePath(candidate);
    } else {
      return null;
    }

    if (fileSet.has(basePath)) return basePath;

    const extensions = [".tsx", ".ts", ".jsx", ".js", ".mjs", ".json", ".css"];
    for (const ext of extensions) {
      if (fileSet.has(basePath + ext)) return basePath + ext;
    }
    for (const ext of [".tsx", ".ts", ".jsx", ".js"]) {
      const idxPath = basePath + "/index" + ext;
      if (fileSet.has(idxPath)) return idxPath;
    }
    return null;
  }

  function buildImportMap(usedExternals, pkgJson) {
    const deps = Object.assign(
      {},
      pkgJson?.devDependencies || {},
      pkgJson?.dependencies || {}
    );

    const reactVer = cleanSemver(deps["react"]) || "18.3.1";
    const reactDomVer = cleanSemver(deps["react-dom"]) || reactVer;

    // Always include React runtime entries if React is used anywhere
    const allSpecifiers = new Set(usedExternals);
    if (deps["react"] || allSpecifiers.has("react") || allSpecifiers.has("react/jsx-runtime")) {
      allSpecifiers.add("react");
      allSpecifiers.add("react/jsx-runtime");
      allSpecifiers.add("react/jsx-dev-runtime");
      allSpecifiers.add("react-dom");
      allSpecifiers.add("react-dom/client");
    }

    const imports = {};
    for (const spec of allSpecifiers) {
      const { pkg, subpath } = parsePackageName(spec);
      const version =
        pkg === "react"
          ? reactVer
          : pkg === "react-dom"
            ? reactDomVer
            : cleanSemver(deps[pkg]);
      const pkgAtVer = version ? `${pkg}@${version}` : pkg;
      const sub = subpath ? `/${subpath}` : "";

      if (pkg === "react") {
        imports[spec] = `https://esm.sh/${pkgAtVer}${sub}`;
      } else if (pkg === "react-dom") {
        imports[spec] = `https://esm.sh/${pkgAtVer}${sub}?deps=react@${reactVer}`;
      } else {
        const needsReactPin = Boolean(deps["react"] || allSpecifiers.has("react"));
        const query = needsReactPin
          ? `?deps=react@${reactVer},react-dom@${reactDomVer}`
          : "";
        imports[spec] = `https://esm.sh/${pkgAtVer}${sub}${query}`;
      }
    }

    return { imports };
  }

  function detectTailwindFromPackageJson(pkgJson) {
    const deps = Object.assign(
      {},
      pkgJson?.devDependencies || {},
      pkgJson?.dependencies || {}
    );
    const tw = deps["tailwindcss"];
    if (!tw) return 0;
    const ver = cleanSemver(tw);
    if (ver.startsWith("4")) return 4;
    return 3;
  }

  function processCssForTailwind(cssText, state) {
    let output = cssText;
    if (/@import\s+["']tailwindcss["']\s*;?/i.test(output)) {
      state.tailwindVersion = 4;
      output = output.replace(/@import\s+["']tailwindcss["']\s*;?/gi, "");
    }
    if (/@tailwind\s+(base|components|utilities|variants)\s*;/i.test(output)) {
      if (state.tailwindVersion < 3) state.tailwindVersion = 3;
      output = output.replace(/@tailwind\s+(base|components|utilities|variants)\s*;/gi, "");
    }
    return output;
  }

  function buildOutputHtml(originalHtml, importMap, tailwindVersion, hasCss, titleFallback) {
    let html =
      originalHtml ||
      `<!DOCTYPE html>
<html lang="ko">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>${titleFallback || "WebApp"}</title>
</head>
<body>
  <div id="root"></div>
</body>
</html>`;

    // Remove dev module script tag pointing to /src/...
    html = html.replace(
      /<script\b[^>]*type\s*=\s*["']module["'][^>]*src\s*=\s*["'][^"']+["'][^>]*>\s*<\/script>/gi,
      ""
    );
    html = html.replace(
      /<script\b[^>]*src\s*=\s*["'][^"']+["'][^>]*type\s*=\s*["']module["'][^>]*>\s*<\/script>/gi,
      ""
    );

    const headInjections = [];
    headInjections.push(
      `<script type="importmap">\n${JSON.stringify(importMap, null, 2)}\n</script>`
    );

    if (tailwindVersion === 4) {
      headInjections.push(
        `<script src="https://cdn.jsdelivr.net/npm/@tailwindcss/browser@4"></script>`
      );
    } else if (tailwindVersion === 3) {
      headInjections.push(`<script src="https://cdn.tailwindcss.com"></script>`);
    }

    if (hasCss) {
      headInjections.push(`<link rel="stylesheet" href="/bundle.css" />`);
    }

    const headSnippet = headInjections.join("\n  ");
    if (/<\/head>/i.test(html)) {
      html = html.replace(/<\/head>/i, `  ${headSnippet}\n</head>`);
    } else {
      html = `${headSnippet}\n${html}`;
    }

    const bodySnippet = `<script type="module" src="/bundle.js"></script>`;
    if (/<\/body>/i.test(html)) {
      html = html.replace(/<\/body>/i, `  ${bodySnippet}\n</body>`);
    } else {
      html = `${html}\n${bodySnippet}`;
    }

    return html;
  }

  function mimeTypeForAsset(ext) {
    switch (ext) {
      case ".svg":
        return "image/svg+xml";
      case ".png":
        return "image/png";
      case ".jpg":
      case ".jpeg":
        return "image/jpeg";
      case ".gif":
        return "image/gif";
      case ".webp":
        return "image/webp";
      case ".ico":
        return "image/x-icon";
      case ".woff":
        return "font/woff";
      case ".woff2":
        return "font/woff2";
      case ".ttf":
        return "font/ttf";
      default:
        return "application/octet-stream";
    }
  }

  function loaderForFile(filePath) {
    const ext = extname(filePath);
    switch (ext) {
      case ".tsx":
        return "tsx";
      case ".ts":
        return "ts";
      case ".jsx":
        return "jsx";
      case ".js":
      case ".mjs":
      case ".cjs":
        return "js";
      case ".json":
        return "json";
      case ".css":
        return "css";
      default:
        return "text";
    }
  }

  window.runWebDeckBuild = async function () {
    const bridge = window.WebDeckBuilderBridge;
    try {
      bridge.onProgress("빌드 엔진(esbuild) 초기화 중...");
      await ensureEsbuildInitialized();

      bridge.onProgress("프로젝트 파일 구조 분석 중...");
      const files = JSON.parse(bridge.listFiles());
      const fileSet = new Set(files.map(normalizePath));

      const readText = (relPath) => bridge.readFileText(relPath);
      const readBase64 = (relPath) => bridge.readFileBase64(relPath);

      let pkgJson = {};
      if (fileSet.has("package.json")) {
        try {
          pkgJson = JSON.parse(readText("package.json"));
        } catch (_) {}
      }

      const originalHtml = fileSet.has("index.html") ? readText("index.html") : "";
      const entryPoint = detectEntryPoint(originalHtml, fileSet);
      if (!entryPoint) {
        throw new Error(
          "진입점 파일(src/main.tsx, src/index.tsx 등)을 찾을 수 없습니다."
        );
      }

      const aliases = parseTsConfigAliases(fileSet, readText);
      const usedExternals = new Set();
      const tailwindState = {
        tailwindVersion: detectTailwindFromPackageJson(pkgJson),
      };

      const virtualFsPlugin = {
        name: "webdeck-vfs",
        setup(build) {
          build.onResolve({ filter: /.*/ }, (args) => {
            // Handle Vite query suffixes (?raw, ?url)
            const [cleanPath, query] = args.path.split("?");

            if (cleanPath === "tailwindcss" || cleanPath.startsWith("tailwindcss/")) {
              tailwindState.tailwindVersion = Math.max(tailwindState.tailwindVersion, 4);
              return { path: "virtual:tailwind-noop.css", namespace: "noop-css" };
            }

            // Entry point itself
            if (args.kind === "entry-point") {
              return { path: normalizePath(cleanPath), namespace: "vfs" };
            }

            // Ignore http(s) URLs and data URLs
            if (/^(https?:|data:)/i.test(cleanPath)) {
              return { path: args.path, external: true };
            }

            const resolved = resolveLocalFile(cleanPath, args.importer, aliases, fileSet);
            if (resolved) {
              if (query === "raw") {
                return { path: resolved, namespace: "vfs-raw" };
              }
              const ext = extname(resolved);
              const assetExts = [
                ".svg",
                ".png",
                ".jpg",
                ".jpeg",
                ".gif",
                ".webp",
                ".ico",
                ".woff",
                ".woff2",
                ".ttf",
              ];
              if (assetExts.includes(ext) || query === "url") {
                return { path: resolved, namespace: "vfs-asset" };
              }
              return { path: resolved, namespace: "vfs" };
            }

            // Treat bare module specifiers as external ESM imports (mapped via importmap)
            if (
              !cleanPath.startsWith("./") &&
              !cleanPath.startsWith("../") &&
              !cleanPath.startsWith("/")
            ) {
              usedExternals.add(cleanPath);
              return { path: cleanPath, external: true };
            }

            return {
              errors: [
                {
                  text: `로컬 모듈을 찾을 수 없습니다: "${args.path}" (from ${args.importer})`,
                },
              ],
            };
          });

          build.onLoad({ filter: /.*/, namespace: "noop-css" }, () => ({
            contents: "",
            loader: "css",
          }));

          build.onLoad({ filter: /.*/, namespace: "vfs-raw" }, (args) => ({
            contents: readText(args.path),
            loader: "text",
          }));

          build.onLoad({ filter: /.*/, namespace: "vfs-asset" }, (args) => {
            const b64 = readBase64(args.path);
            const mime = mimeTypeForAsset(extname(args.path));
            return {
              contents: `export default "data:${mime};base64,${b64}";`,
              loader: "js",
            };
          });

          build.onLoad({ filter: /.*/, namespace: "vfs" }, (args) => {
            const loader = loaderForFile(args.path);
            let contents = readText(args.path);
            if (loader === "css") {
              contents = processCssForTailwind(contents, tailwindState);
            }
            return { contents, loader };
          });
        },
      };

      bridge.onProgress(`소스 번들링 중 (${entryPoint})...`);
      const result = await window.esbuild.build({
        entryPoints: [entryPoint],
        bundle: true,
        write: false,
        format: "esm",
        target: ["es2020", "chrome90"],
        jsx: "automatic",
        outdir: "out",
        entryNames: "bundle",
        define: {
          "process.env.NODE_ENV": '"production"',
          "import.meta.env": JSON.stringify({
            MODE: "production",
            DEV: false,
            PROD: true,
            BASE_URL: "/",
          }),
          "import.meta.env.MODE": '"production"',
          "import.meta.env.DEV": "false",
          "import.meta.env.PROD": "true",
          "import.meta.env.BASE_URL": '"/"',
        },
        plugins: [virtualFsPlugin],
      });

      bridge.onProgress("실행 번들 저장 중...");
      let hasCss = false;
      for (const file of result.outputFiles) {
        if (file.path.endsWith(".js")) {
          bridge.writeOutputFile("bundle.js", file.text);
        } else if (file.path.endsWith(".css")) {
          bridge.writeOutputFile("bundle.css", file.text);
          hasCss = file.text.trim().length > 0;
        }
      }

      const importMap = buildImportMap(usedExternals, pkgJson);
      const outHtml = buildOutputHtml(
        originalHtml,
        importMap,
        tailwindState.tailwindVersion,
        hasCss,
        pkgJson?.name || "WebApp"
      );
      bridge.writeOutputFile("index.html", outHtml);

      bridge.onSuccess(
        JSON.stringify({
          entryPoint,
          externalCount: Object.keys(importMap.imports).length,
          tailwindVersion: tailwindState.tailwindVersion,
        })
      );
    } catch (err) {
      const msg =
        err && err.message ? err.message : String(err || "알 수 없는 빌드 오류");
      bridge.onError(msg);
    }
  };
})();
