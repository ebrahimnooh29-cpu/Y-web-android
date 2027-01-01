package com.yweb.ide

import java.io.File

object StarterTemplates {

    fun ensureDemoProject(projectDir: File) {
        if (!projectDir.exists()) projectDir.mkdirs()
        val index = File(projectDir, "index.html")
        if (!index.exists()) {
            index.writeText(
                """<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>مشروع Y-web</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <div class="card">
    <h1>مرحباً بك في Y-web</h1>
    <p>مشروع متعدد الملفات يعمل مباشرة داخل التطبيق عبر الخادم المحلي المدمج.</p>
    <button onclick="testConsole()">اختبار Console</button>
    <div id="output"></div>
  </div>
  <script src="app.js"></script>
</body>
</html>
""".trimIndent()
            )
        }
        val css = File(projectDir, "style.css")
        if (!css.exists()) {
            css.writeText(
                """body {
  font-family: system-ui, sans-serif;
  background: #0f172a;
  color: #f8fafc;
  display: grid;
  place-items: center;
  min-height: 100vh;
  margin: 0;
}
.card {
  background: #1e293b;
  padding: 24px;
  border-radius: 14px;
  border: 1px solid #334155;
  max-width: 360px;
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
                """function testConsole() {
  const now = new Date().toLocaleTimeString();
  console.log("Y-web Console OK @ " + now);
  const out = document.querySelector("#output");
  if (out) {
    out.textContent = "تم التنفيذ بنجاح: " + now;
  }
}
""".trimIndent()
            )
        }
        val php = File(projectDir, "api.php")
        if (!php.exists()) {
            php.writeText(
                """<?php
header("Content-Type: application/json; charset=utf-8");

${'$'}items = [
  ["id" => 1, "name" => "تطبيق ويب طلابي", "status" => "ready"],
  ["id" => 2, "name" => "نموذج API محلي", "status" => "active"]
];

echo json_encode(["ok" => true, "items" => ${'$'}items], JSON_UNESCAPED_UNICODE);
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
    <form action="process.php" method="POST">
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
${'$'}dsn = "mysql:host=127.0.0.1;dbname=school_db;charset=utf8mb4";
${'$'}db_user = "root";
${'$'}db_pass = "";

try {
  ${'$'}pdo = new PDO(${'$'}dsn, ${'$'}db_user, ${'$'}db_pass, [
    PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
    PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC
  ]);
  ${'$'}stmt = ${'$'}pdo->prepare("SELECT id, full_name FROM students ORDER BY id DESC");
  ${'$'}stmt->execute();
  ${'$'}rows = ${'$'}stmt->fetchAll();
  header("Content-Type: application/json; charset=utf-8");
  echo json_encode(["ok" => true, "data" => ${'$'}rows], JSON_UNESCAPED_UNICODE);
} catch (PDOException ${'$'}e) {
  http_response_code(500);
  echo json_encode(["ok" => false, "error" => ${'$'}e->getMessage()]);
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
    echo json_encode(["ok" => true, "saved" => true]);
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
);

INSERT INTO students (full_name, email) VALUES ('طالب 1', 'student1@example.edu');
SELECT * FROM students ORDER BY id DESC;
""".trimIndent()
                )
                f
            }
        }
    }
}
