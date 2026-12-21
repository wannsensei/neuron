package com.example.feature

import com.example.ui.components.MdBlock
import com.example.ui.components.RichMarkdownParser
import java.util.Locale

data class ArtifactItem(
    val id: String,
    val groupKey: String,
    val version: Int,
    val title: String,
    val language: String,
    val code: String,
    val messageId: String,
    val createdAt: Long,
) {
    val lineCount: Int get() = code.lines().size
    val isRunnable: Boolean get() = ArtifactSupport.isRunnableLanguage(language)
}

enum class ArtifactViewport(val label: String, val widthDp: Int?) {
    MOBILE("Mobile", 390),
    TABLET("Tablet", 768),
    DESKTOP("Full", null),
}

enum class ConsoleLevel { LOG, WARN, ERROR }

data class PlaygroundConsoleEntry(
    val level: ConsoleLevel,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class ArtifactFileMeta(
    val fileName: String,
    val mimeType: String,
)

object ArtifactSupport {
    private val RUNNABLE_LANGS = setOf(
        "html", "htm", "xml", "svg", "css", "js", "javascript", "mjs",
        "json", "md", "markdown", "mermaid", "jsx", "tsx", "react",
    )

    fun normalizeLanguage(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.US).substringBefore(' ').substringBefore(':')
        return when (cleaned) {
            "htm" -> "html"
            "javascript", "mjs" -> "js"
            "markdown" -> "md"
            "react" -> "jsx"
            else -> cleaned.ifBlank { "txt" }
        }
    }

    fun isRunnableLanguage(raw: String): Boolean {
        val norm = normalizeLanguage(raw)
        return norm in RUNNABLE_LANGS
    }

    fun requiresOnlineRuntime(raw: String): Boolean {
        val norm = normalizeLanguage(raw)
        return norm == "mermaid" || norm == "jsx" || norm == "tsx"
    }

    fun suggestedFileMeta(rawLanguage: String, title: String = "artifact"): ArtifactFileMeta {
        val lang = normalizeLanguage(rawLanguage)
        val safeBase = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(36)
            .ifBlank { "neuron-artifact" }
        return when (lang) {
            "html" -> ArtifactFileMeta("$safeBase.html", "text/html")
            "svg" -> ArtifactFileMeta("$safeBase.svg", "image/svg+xml")
            "css" -> ArtifactFileMeta("$safeBase.css", "text/css")
            "js" -> ArtifactFileMeta("$safeBase.js", "application/javascript")
            "ts" -> ArtifactFileMeta("$safeBase.ts", "text/plain")
            "jsx" -> ArtifactFileMeta("$safeBase.jsx", "text/plain")
            "tsx" -> ArtifactFileMeta("$safeBase.tsx", "text/plain")
            "json" -> ArtifactFileMeta("$safeBase.json", "application/json")
            "md" -> ArtifactFileMeta("$safeBase.md", "text/markdown")
            "mermaid" -> ArtifactFileMeta("$safeBase.mmd", "text/plain")
            "py", "python" -> ArtifactFileMeta("$safeBase.py", "text/x-python")
            "kt", "kotlin" -> ArtifactFileMeta("$safeBase.kt", "text/plain")
            "java" -> ArtifactFileMeta("$safeBase.java", "text/plain")
            "sql" -> ArtifactFileMeta("$safeBase.sql", "application/sql")
            "sh", "bash", "zsh" -> ArtifactFileMeta("$safeBase.sh", "text/plain")
            "yaml", "yml" -> ArtifactFileMeta("$safeBase.yaml", "text/yaml")
            "xml" -> ArtifactFileMeta("$safeBase.xml", "application/xml")
            else -> ArtifactFileMeta("$safeBase.txt", "text/plain")
        }
    }

    /**
     * Infers a human-friendly title from HTML <title>, Markdown heading, CSS/JS comment, or fallback.
     */
    fun inferTitle(language: String, code: String, blockIndex: Int = 1): String {
        val norm = normalizeLanguage(language)
        if (norm == "html" || norm == "xml") {
            val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(code)?.groupValues?.getOrNull(1)?.trim()
            if (!titleMatch.isNullOrBlank()) return titleMatch.take(48)
        }
        if (norm == "md") {
            val heading = code.lines().firstOrNull { it.trimStart().startsWith("#") }
                ?.trimStart('#', ' ')?.trim()
            if (!heading.isNullOrBlank()) return heading.take(48)
        }
        val firstComment = code.lines().take(5).firstNotNullOfOrNull { line ->
            val t = line.trim()
            when {
                t.startsWith("//") -> t.removePrefix("//").trim()
                t.startsWith("<!--") -> t.removePrefix("<!--").removeSuffix("-->").trim()
                t.startsWith("/*") -> t.removePrefix("/*").removeSuffix("*/").trim()
                else -> null
            }?.takeIf { it.length in 3..48 }
        }
        if (!firstComment.isNullOrBlank()) return firstComment

        return when (norm) {
            "html" -> "Web Preview #$blockIndex"
            "svg" -> "SVG Graphic #$blockIndex"
            "js" -> "JavaScript Runner #$blockIndex"
            "css" -> "CSS Style #$blockIndex"
            "json" -> "JSON Inspector #$blockIndex"
            "md" -> "Markdown Doc #$blockIndex"
            "mermaid" -> "Mermaid Diagram #$blockIndex"
            "jsx", "tsx" -> "React Artifact #$blockIndex"
            else -> "${norm.uppercase(Locale.US)} Snippet #$blockIndex"
        }
    }

    /**
     * Extracts runnable/previewable artifacts across assistant messages in thread order,
     * grouping same-title/same-language revisions as v1, v2, v3...
     */
    fun extractArtifactsFromNodes(nodes: List<ResolvedBranchNode>): List<ArtifactItem> {
        val result = mutableListOf<ArtifactItem>()
        val versionCounts = mutableMapOf<String, Int>()
        var globalIdx = 0

        nodes.forEach { node ->
            val msg = node.message
            if (msg.role != "ASSISTANT" || msg.content.isBlank()) return@forEach
            val blocks = RichMarkdownParser.parseBlocks(msg.content)
            blocks.forEachIndexed { idx, block ->
                if (block !is MdBlock.CodeBlock) return@forEachIndexed
                val code = block.code.trim()
                if (code.length < 16) return@forEachIndexed
                val normLang = normalizeLanguage(block.lang)
                if (!isRunnableLanguage(normLang)) return@forEachIndexed

                globalIdx++
                val inferred = inferTitle(normLang, code, globalIdx)
                val normalizedTitle = inferred.lowercase(Locale.US)
                    .replace(Regex("#\\d+$"), "")
                    .replace(Regex("[^a-z0-9]+"), "-")
                    .trim('-')
                    .ifBlank { normLang }
                val groupKey = if (normalizedTitle.endsWith("preview") || normalizedTitle.endsWith("graphic") ||
                    normalizedTitle.endsWith("runner") || normalizedTitle.endsWith("snippet")
                ) {
                    "$normLang:default"
                } else {
                    "$normLang:$normalizedTitle"
                }
                val version = (versionCounts[groupKey] ?: 0) + 1
                versionCounts[groupKey] = version

                result.add(
                    ArtifactItem(
                        id = "${msg.id}_code_$idx",
                        groupKey = groupKey,
                        version = version,
                        title = inferred,
                        language = normLang,
                        code = code,
                        messageId = msg.id,
                        createdAt = msg.createdAt,
                    ),
                )
            }
        }
        return result
    }

    /**
     * Wraps user/AI code in a self-contained HTML document with safe console forwarding
     * (via standard console.log/warn/error + window.onerror → WebChromeClient.onConsoleMessage;
     * zero addJavascriptInterface bridges).
     */
    fun buildSandboxHtml(
        language: String,
        code: String,
        isDark: Boolean,
        localOnly: Boolean = false,
    ): String {
        val norm = normalizeLanguage(language)
        val bg = if (isDark) "#0B1115" else "#F8FAFC"
        val fg = if (isDark) "#E2E8F0" else "#0F172A"
        val muted = if (isDark) "#94A3B8" else "#475569"
        val card = if (isDark) "#131C22" else "#FFFFFF"
        val border = if (isDark) "#26333D" else "#E2E8F0"
        val accent = if (isDark) "#2DD4BF" else "#0F766E"

        val errorHook = """
<script>
(function(){
  window.addEventListener('error', function(e){
    try { console.error('[RuntimeError] ' + (e.message || 'Unknown error') + (e.lineno ? ' (line ' + e.lineno + ')' : '')); } catch(_){}
  });
  window.addEventListener('unhandledrejection', function(e){
    try { console.error('[PromiseRejection] ' + (e.reason && e.reason.message ? e.reason.message : String(e.reason))); } catch(_){}
  });
})();
</script>
""".trimIndent()

        return when (norm) {
            "html", "xml" -> {
                val trimmed = code.trim()
                when {
                    trimmed.contains("<head", ignoreCase = true) -> {
                        trimmed.replaceFirst(
                            Regex("(<head[^>]*>)", RegexOption.IGNORE_CASE),
                            "$1\n$errorHook\n",
                        )
                    }
                    trimmed.contains("<html", ignoreCase = true) -> {
                        trimmed.replaceFirst(
                            Regex("(<html[^>]*>)", RegexOption.IGNORE_CASE),
                            "$1\n<head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">$errorHook</head>\n",
                        )
                    }
                    else -> """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { font-family: system-ui, -apple-system, sans-serif; margin: 16px; background: $bg; color: $fg; line-height: 1.5; }
</style>
</head>
<body>
$trimmed
</body>
</html>
                    """.trimIndent()
                }
            }

            "svg" -> """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  html, body { margin: 0; padding: 16px; min-height: 100vh; display: flex; align-items: center; justify-content: center; background: $bg; color: $fg; box-sizing: border-box; }
  svg { max-width: 100%; height: auto; border-radius: 12px; background: $card; border: 1px solid $border; padding: 8px; }
</style>
</head>
<body>
$code
</body>
</html>
            """.trimIndent()

            "css" -> """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { font-family: system-ui, -apple-system, sans-serif; margin: 16px; background: $bg; color: $fg; }
  .preview-box { background: $card; border: 1px solid $border; border-radius: 12px; padding: 20px; }
</style>
<style>
$code
</style>
</head>
<body>
  <div class="preview-box">
    <h1>CSS Live Preview</h1>
    <p>Paragraph text styled with your CSS rules.</p>
    <button type="button">Primary Action</button>
    <div class="card">Card / Container Sample</div>
  </div>
</body>
</html>
            """.trimIndent()

            "js" -> {
                val safeScript = code.replace("</script>", "<\\/script>", ignoreCase = true)
                """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; margin: 0; padding: 14px; background: $bg; color: $fg; font-size: 13px; }
  .header { color: $muted; font-size: 11px; margin-bottom: 10px; border-bottom: 1px solid $border; padding-bottom: 6px; }
  .log { padding: 6px 8px; border-bottom: 1px solid $border; white-space: pre-wrap; word-break: break-word; }
  .warn { color: #F59E0B; }
  .err { color: #EF4444; }
  #app { margin-bottom: 12px; font-family: system-ui, sans-serif; }
</style>
</head>
<body>
  <div id="app"></div>
  <div class="header">JavaScript Sandbox Output (Offline)</div>
  <div id="out"></div>
  <script>
  (function(){
    const out = document.getElementById('out');
    function fmt(a){
      if (typeof a === 'string') return a;
      try { return JSON.stringify(a, null, 2); } catch(_) { return String(a); }
    }
    function append(cls, args){
      const d = document.createElement('div');
      d.className = 'log ' + cls;
      d.textContent = Array.from(args).map(fmt).join(' ');
      out.appendChild(d);
    }
    const origLog = console.log.bind(console);
    const origWarn = console.warn.bind(console);
    const origErr = console.error.bind(console);
    console.log = function(){ append('', arguments); origLog.apply(console, arguments); };
    console.warn = function(){ append('warn', arguments); origWarn.apply(console, arguments); };
    console.error = function(){ append('err', arguments); origErr.apply(console, arguments); };
    try {
      $safeScript
    } catch (e) {
      console.error((e && e.stack) ? e.stack : String(e));
    }
  })();
  </script>
</body>
</html>
                """.trimIndent()
            }

            "json" -> {
                val escaped = escapeHtml(code)
                """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; margin: 14px; background: $bg; color: $fg; font-size: 13px; }
  .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; font-size: 11px; margin-bottom: 10px; background: $card; border: 1px solid $border; }
  .ok { color: #10B981; } .bad { color: #EF4444; }
  pre { background: $card; border: 1px solid $border; border-radius: 12px; padding: 12px; overflow-x: auto; white-space: pre-wrap; word-break: break-word; }
</style>
</head>
<body>
  <div id="status" class="badge">Validating JSON…</div>
  <pre id="raw">$escaped</pre>
  <script>
    const rawEl = document.getElementById('raw');
    const st = document.getElementById('status');
    try {
      const parsed = JSON.parse(rawEl.textContent);
      rawEl.textContent = JSON.stringify(parsed, null, 2);
      st.textContent = 'Valid JSON (' + (Array.isArray(parsed) ? parsed.length + ' items' : Object.keys(parsed || {}).length + ' keys') + ')';
      st.classList.add('ok');
      console.log('JSON parsed cleanly.');
    } catch (e) {
      st.textContent = 'Invalid JSON: ' + e.message;
      st.classList.add('bad');
      console.error('JSON parse error: ' + e.message);
    }
  </script>
</body>
</html>
                """.trimIndent()
            }

            "md" -> {
                val escaped = escapeHtml(code)
                """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { font-family: system-ui, -apple-system, sans-serif; margin: 0; padding: 20px; background: $bg; color: $fg; line-height: 1.65; max-width: 760px; }
  h1, h2, h3 { line-height: 1.25; margin: 18px 0 8px; }
  code { background: $card; border: 1px solid $border; padding: 2px 5px; border-radius: 5px; font-family: ui-monospace, monospace; font-size: 0.9em; }
  pre { background: $card; border: 1px solid $border; padding: 12px; border-radius: 10px; overflow-x: auto; }
  blockquote { border-left: 3px solid $accent; margin: 10px 0; padding: 6px 12px; color: $muted; background: $card; border-radius: 0 8px 8px 0; }
  hr { border: 0; border-top: 1px solid $border; margin: 16px 0; }
</style>
</head>
<body>
<div id="md"></div>
<script id="src" type="text/plain">$escaped</script>
<script>
  const src = document.getElementById('src').textContent;
  const lines = src.split('\n');
  let html = '';
  let inCode = false;
  for (let line of lines) {
    if (line.trim().startsWith('```')) {
      html += inCode ? '</code></pre>' : '<pre><code>';
      inCode = !inCode;
      continue;
    }
    if (inCode) { html += line.replace(/</g,'&lt;') + '\n'; continue; }
    if (line.startsWith('### ')) html += '<h3>' + inline(line.slice(4)) + '</h3>';
    else if (line.startsWith('## ')) html += '<h2>' + inline(line.slice(3)) + '</h2>';
    else if (line.startsWith('# ')) html += '<h1>' + inline(line.slice(2)) + '</h1>';
    else if (line.startsWith('> ')) html += '<blockquote>' + inline(line.slice(2)) + '</blockquote>';
    else if (line.trim() === '---') html += '<hr>';
    else if (line.trim().startsWith('- ') || line.trim().startsWith('* ')) html += '<p style="margin:4px 0 4px 14px">• ' + inline(line.trim().slice(2)) + '</p>';
    else if (line.trim() === '') html += '<div style="height:6px"></div>';
    else html += '<p style="margin:6px 0">' + inline(line) + '</p>';
  }
  if (inCode) html += '</code></pre>';
  function inline(t) {
    return t.replace(/&/g,'&amp;').replace(/</g,'&lt;')
      .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
      .replace(/\*(.*?)\*/g, '<em>$1</em>')
      .replace(/`([^`]+)`/g, '<code>$1</code>');
  }
  document.getElementById('md').innerHTML = html;
</script>
</body>
</html>
                """.trimIndent()
            }

            "mermaid" -> {
                val escaped = escapeHtml(code)
                if (localOnly) {
                    buildOfflineNoticeHtml("Mermaid Diagram", escaped, bg, fg, muted, card, border)
                } else {
                    """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { margin: 0; padding: 16px; background: $bg; color: $fg; font-family: system-ui, sans-serif; }
  .note { color: $muted; font-size: 12px; margin-bottom: 10px; }
  pre.fallback { background: $card; border: 1px solid $border; padding: 12px; border-radius: 10px; overflow-x: auto; font-size: 12px; }
</style>
<script type="module">
  import mermaid from 'https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.esm.min.mjs';
  try {
    mermaid.initialize({ startOnLoad: false, theme: '${if (isDark) "dark" else "default"}' });
    const src = document.getElementById('mmd-src').textContent;
    const { svg } = await mermaid.render('graphDiv', src);
    document.getElementById('target').innerHTML = svg;
    console.log('Mermaid diagram rendered.');
  } catch (e) {
    console.error('Mermaid render error: ' + e.message);
    document.getElementById('target').innerHTML = '<pre class="fallback">' + document.getElementById('mmd-src').innerHTML + '</pre>';
  }
</script>
</head>
<body>
  <div class="note">Mermaid Preview (uses CDN when online; offline shows source)</div>
  <div id="target"><pre class="fallback" id="mmd-src">$escaped</pre></div>
</body>
</html>
                    """.trimIndent()
                }
            }

            "jsx", "tsx" -> {
                val escaped = escapeHtml(code)
                if (localOnly) {
                    buildOfflineNoticeHtml("React / JSX Preview", escaped, bg, fg, muted, card, border)
                } else {
                    val safeCode = code.replace("</script>", "<\\/script>", ignoreCase = true)
                    """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
$errorHook
<style>
  body { margin: 0; padding: 16px; background: $bg; color: $fg; font-family: system-ui, -apple-system, sans-serif; }
  .banner { font-size: 11px; color: $muted; margin-bottom: 10px; }
  pre.fallback { background: $card; border: 1px solid $border; padding: 12px; border-radius: 10px; overflow-x: auto; font-size: 12px; }
</style>
<script crossorigin src="https://unpkg.com/react@18/umd/react.production.min.js"></script>
<script crossorigin src="https://unpkg.com/react-dom@18/umd/react-dom.production.min.js"></script>
<script src="https://unpkg.com/@babel/standalone/babel.min.js"></script>
</head>
<body>
  <div class="banner">React Artifact Sandbox (CDN required; Local-Only blocks external loads)</div>
  <div id="root"><pre class="fallback">$escaped</pre></div>
  <script type="text/babel" data-presets="react">
    try {
      const { useState, useEffect, useMemo, useRef, useCallback } = React;
      $safeCode
      const candidate = (typeof App !== 'undefined' && App)
        || (typeof Component !== 'undefined' && Component)
        || null;
      if (candidate) {
        ReactDOM.createRoot(document.getElementById('root')).render(React.createElement(candidate));
        console.log('React component mounted.');
      } else {
        console.warn('Define function App() { ... } or render via ReactDOM to preview React JSX.');
      }
    } catch (e) {
      console.error('React render error: ' + e.message);
    }
  </script>
</body>
</html>
                    """.trimIndent()
                }
            }

            else -> buildOfflineNoticeHtml(norm.uppercase(Locale.US), escapeHtml(code), bg, fg, muted, card, border)
        }
    }

    private fun buildOfflineNoticeHtml(
        title: String,
        escapedCode: String,
        bg: String,
        fg: String,
        muted: String,
        card: String,
        border: String,
    ): String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
  body { font-family: system-ui, sans-serif; margin: 16px; background: $bg; color: $fg; }
  .banner { background: $card; border: 1px solid $border; border-radius: 10px; padding: 12px; margin-bottom: 12px; font-size: 13px; color: $muted; }
  pre { background: $card; border: 1px solid $border; border-radius: 10px; padding: 12px; overflow-x: auto; font-size: 12px; font-family: ui-monospace, monospace; }
</style>
</head>
<body>
  <div class="banner"><strong>$title</strong> — Offline / Local-Only mode blocks external CDN runtimes. Switch to Code tab to inspect/edit, or turn off Local-Only for CDN previews.</div>
  <pre>$escapedCode</pre>
</body>
</html>
    """.trimIndent()

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
