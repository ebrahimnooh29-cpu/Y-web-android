package com.yweb.ide

import android.content.Context
import java.io.File

object StarterTemplates {

    private const val GUIDE_VERSION = "4.2.1"
    private val guideAssets = listOf(
        "index.html",
        "guide.css",
        "guide.js",
        "database-guide.md",
        "termux-commands.sh"
    )

    fun ensureGuideProject(guideDir: File, context: Context) {
        if (!guideDir.exists()) guideDir.mkdirs()
        val verFile = File(guideDir, ".yweb_guide_ver")
        val installedVer = try { if (verFile.exists()) verFile.readText().trim() else "" } catch (_: Exception) { "" }
        val needsRefresh = installedVer != GUIDE_VERSION

        for (name in guideAssets) {
            val dest = File(guideDir, name)
            if (!dest.exists() || needsRefresh) {
                try {
                    context.assets.open("guide/$name").use { inp ->
                        dest.outputStream().use { out -> inp.copyTo(out) }
                    }
                } catch (_: Exception) {
                }
            }
        }
        try {
            verFile.writeText(GUIDE_VERSION)
        } catch (_: Exception) {
        }
    }

    fun isUnmodifiedOldDemo(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        if (!dir.name.equals("DemoProject", ignoreCase = true)) return false
        val files = dir.listFiles()?.filter { !it.name.startsWith(".") } ?: return true
        if (files.isEmpty()) return true
        val allowed = setOf("index.html", "style.css", "app.js", "api.php")
        if (files.any { it.name !in allowed }) return false
        val idx = File(dir, "index.html")
        if (!idx.exists()) return false
        val txt = try { idx.readText() } catch (_: Exception) { "" }
        return txt.contains("مرحباً بك في Y-web") && txt.contains("الخادم المحلي المدمج")
    }

    fun createNewProject(projectDir: File, projectName: String = projectDir.name) {
        if (!projectDir.exists()) projectDir.mkdirs()
        val safeTitle = projectName.ifBlank { projectDir.name }
        val index = File(projectDir, "index.html")
        if (!index.exists()) {
            index.writeText(
                """<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>$safeTitle</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <main class="card">
    <h1>$safeTitle</h1>
    <p>مشروع جديد جاهز للتطوير داخل Y-web.</p>
    <button id="testBtn" type="button">اختبار JavaScript</button>
    <div id="output"></div>
  </main>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()
            )
        }
        val css = File(projectDir, "style.css")
        if (!css.exists()) {
            css.writeText(
                """* { box-sizing: border-box; }
body {
  font-family: system-ui, sans-serif;
  background: #0f172a;
  color: #f8fafc;
  display: grid;
  place-items: center;
  min-height: 100vh;
  margin: 0;
  padding: 16px;
}
.card {
  background: #1e293b;
  padding: 24px;
  border-radius: 14px;
  border: 1px solid #334155;
  width: 100%;
  max-width: 420px;
  text-align: center;
}
button {
  background: #007acc;
  color: #fff;
  border: none;
  padding: 10px 18px;
  border-radius: 8px;
  font-size: 15px;
  cursor: pointer;
}
#output {
  margin-top: 14px;
  color: #4ec9b0;
  font-weight: 600;
}
""".trimIndent()
            )
        }
        val js = File(projectDir, "app.js")
        if (!js.exists()) {
            js.writeText(
                """const btn = document.getElementById("testBtn");
const out = document.getElementById("output");
if (btn && out) {
  btn.addEventListener("click", () => {
    const now = new Date().toLocaleTimeString();
    console.log("$safeTitle OK @ " + now);
    out.textContent = "يعمل بنجاح: " + now;
  });
}
""".trimIndent()
            )
        }
        val php = File(projectDir, "api.php")
        if (!php.exists()) {
            php.writeText(
                """<?php
header("Content-Type: application/json; charset=utf-8");

echo json_encode([
    "ok" => true,
    "project" => "$safeTitle",
    "time" => date("Y-m-d H:i:s")
], JSON_UNESCAPED_UNICODE);
""".trimIndent()
            )
        }
    }

    fun applyTemplate(projectDir: File, templateKey: String): File {
        if (!projectDir.exists()) projectDir.mkdirs()
        return when (templateKey) {
            "html5" -> {
                val f = File(projectDir, "page.html")
                f.writeText(
                    """<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>صفحة HTML5</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <main class="container">
    <h1>عنوان الصفحة</h1>
    <form action="api.php" method="POST">
      <input type="text" name="student_name" placeholder="اسم الطالب" required>
      <button type="submit">إرسال</button>
    </form>
  </main>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()
                )
                f
            }
            "pdo_crud" -> {
                val f = File(projectDir, "db_crud.php")
                f.writeText(
                    """<?php
header("Content-Type: application/json; charset=utf-8");

${'$'}dsn = "mysql:host=127.0.0.1;port=3306;dbname=stydent_school;charset=utf8mb4";
${'$'}db_user = "root";
${'$'}db_pass = "";

try {
  ${'$'}pdo = new PDO(${'$'}dsn, ${'$'}db_user, ${'$'}db_pass, [
    PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
    PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC
  ]);
  ${'$'}stmt = ${'$'}pdo->prepare("SELECT id, full_name FROM students ORDER BY id DESC");
  ${'$'}stmt->execute();
  echo json_encode(["ok" => true, "data" => ${'$'}stmt->fetchAll()], JSON_UNESCAPED_UNICODE);
} catch (Throwable ${'$'}e) {
  http_response_code(500);
  error_log(${'$'}e->getMessage());
  echo json_encode(["ok" => false, "error" => "تعذر الاتصال بقاعدة البيانات المحلية"], JSON_UNESCAPED_UNICODE);
}
""".trimIndent()
                )
                f
            }
            "json_api" -> {
                val data = File(projectDir, "data.json")
                if (!data.exists()) {
                    data.writeText("{\n  \"students\": [\n    { \"id\": 1, \"name\": \"طالب تجريبي\" }\n  ]\n}\n")
                }
                val f = File(projectDir, "json_api.php")
                f.writeText(
                    """<?php
header("Content-Type: application/json; charset=utf-8");
header("Access-Control-Allow-Origin: *");

${'$'}file_path = __DIR__ . "/data.json";
if (${'$'}_SERVER["REQUEST_METHOD"] === "POST") {
  ${'$'}raw_input = file_get_contents("php://input");
  ${'$'}payload = json_decode(${'$'}raw_input, true);
  if (is_array(${'$'}payload)) {
    file_put_contents(${'$'}file_path, json_encode(${'$'}payload, JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE));
    echo json_encode(["ok" => true, "saved" => true], JSON_UNESCAPED_UNICODE);
    exit;
  }
}
echo file_exists(${'$'}file_path) ? file_get_contents(${'$'}file_path) : json_encode(["students" => []]);
""".trimIndent()
                )
                f
            }
            else -> {
                val f = File(projectDir, "schema.sql")
                f.writeText(
                    """CREATE TABLE IF NOT EXISTS students (
  id INT AUTO_INCREMENT PRIMARY KEY,
  full_name VARCHAR(120) NOT NULL,
  email VARCHAR(120) UNIQUE,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO students (full_name, email) VALUES ('طالب 1', 'student1@example.edu');
SELECT * FROM students ORDER BY id DESC;
""".trimIndent()
                )
                f
            }
        }
    }
}
