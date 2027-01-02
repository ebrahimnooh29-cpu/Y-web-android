function switchTab(btn) {
  document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
  document.querySelectorAll('.panel-section').forEach(s => s.classList.remove('active'));
  btn.classList.add('active');
  const sec = document.getElementById(btn.dataset.target);
  if (sec) sec.classList.add('active');
}

function copyText(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const text = el.innerText;
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(text)
      .then(() => showToast('تم النسخ إلى الحافظة'))
      .catch(() => fallbackCopy(text));
  } else {
    fallbackCopy(text);
  }
}

function fallbackCopy(text) {
  const ta = document.createElement('textarea');
  ta.value = text;
  document.body.appendChild(ta);
  ta.select();
  document.execCommand('copy');
  ta.remove();
  showToast('تم النسخ إلى الحافظة');
}

function showToast(msg) {
  const t = document.getElementById('toast');
  if (!t) return;
  t.textContent = msg;
  t.classList.add('show');
  setTimeout(() => t.classList.remove('show'), 1800);
}

function buildDbSyncCmd() {
  const dbNameEl = document.getElementById('dbNameInput');
  const dbName = (dbNameEl ? dbNameEl.value.trim() : '') || 'stydent_school';
  const safeName = dbName.replace(/[^A-Za-z0-9_]/g, '_');
  const out = document.getElementById('dbSyncPreview');
  if (!out) return;
  out.textContent =
`DB_DIR="/storage/emulated/0/Download/YwebWorkspace/database"
BACKUP_DIR="$HOME/yweb_db_backups"
mkdir -p "$DB_DIR" "$BACKUP_DIR"

# مزامنة آمنة للملفات الأحدث فقط بدون تصفير
cp -u "$DB_DIR"/*.sql "$DB_DIR"/*.sqlite "$DB_DIR"/*.sqlite3 "$DB_DIR"/*.db "$BACKUP_DIR"/ 2>/dev/null || true

# تصدير القاعدة من MariaDB إلى مجلد database المشترك
if mariadb-admin -h 127.0.0.1 -P 3306 -u root ping >/dev/null 2>&1; then
  mariadb-dump -h 127.0.0.1 -P 3306 -u root --single-transaction --databases ${safeName} > "$BACKUP_DIR/${safeName}_$(date +%Y%m%d_%H%M%S).sql"
  cp -f "$BACKUP_DIR"/${safeName}_*.sql "$DB_DIR/${safeName}.sql" 2>/dev/null || true
fi`;
  showToast('تم تحديث أمر مزامنة قاعدة البيانات');
}

function previewGeminiConfig() {
  const model = document.getElementById('geminiModel').value;
  const key = document.getElementById('geminiKey').value.trim();
  const ep = document.getElementById('geminiEndpoint');
  ep.textContent = 'https://generativelanguage.googleapis.com/v1beta/models/' + model + ':generateContent';
  const status = document.getElementById('geminiStatus');
  status.textContent = key
    ? 'تم تجهيز النموذج ' + model + ' (المفتاح مؤقت بالذاكرة فقط ولا يُحفظ في الملف).'
    : 'تم تحديث النموذج إلى ' + model + '. أدخل مفتاح Gemini API في إعدادات التطبيق قبل الإرسال.';
  showToast('تم تحديث إعداد Gemini');
}

function parseAndBuildGit() {
  const raw = document.getElementById('ghUrl').value.trim();
  let branch = document.getElementById('ghBranch').value.trim() || 'main';
  let slug = 'owner/repo';

  if (raw) {
    const sshMatch = raw.match(/git@github\.com:([^/]+\/[^/.]+)(?:\.git)?/i);
    const httpsMatch = raw.match(/github\.com\/([^/]+\/[^/]+?)(?:\.git)?(?:\/tree\/([^/?#]+))?(?:[/?#]|$)/i);
    if (sshMatch) {
      slug = sshMatch[1];
    } else if (httpsMatch) {
      slug = httpsMatch[1];
      if (httpsMatch[2]) {
        branch = httpsMatch[2];
        document.getElementById('ghBranch').value = branch;
      }
    } else if (/^[^/\s]+\/[^/\s]+$/.test(raw)) {
      slug = raw.replace(/\.git$/i, '');
    }
  }

  document.getElementById('ghParsed').textContent = 'المستودع المستخرج: ' + slug + ' • الفرع: ' + branch;
  document.getElementById('ghCmd').textContent =
`git status
git remote set-url origin https://github.com/${slug}.git
git fetch origin
git pull --rebase origin ${branch}
git add . && git commit -m "sync from Y-web" && git push origin ${branch}`;
  showToast('تم تحليل الرابط وتحديث الأوامر');
}

const searchEl = document.getElementById('searchInput');
if (searchEl) {
  searchEl.addEventListener('input', (e) => {
    const q = e.target.value.trim().toLowerCase();
    document.querySelectorAll('.panel-section').forEach(sec => {
      const cards = sec.querySelectorAll('.searchable');
      let anyVisible = false;
      cards.forEach(card => {
        const match = !q || card.innerText.toLowerCase().includes(q);
        card.style.display = match ? '' : 'none';
        if (match) anyVisible = true;
      });
      if (q) sec.classList.toggle('active', anyVisible);
    });
  });
}

function resetFilters() {
  if (searchEl) searchEl.value = '';
  document.querySelectorAll('.searchable').forEach(card => card.style.display = '');
  const activeBtn = document.querySelector('.tab-btn.active') || document.querySelector('.tab-btn');
  if (activeBtn) switchTab(activeBtn);
}
