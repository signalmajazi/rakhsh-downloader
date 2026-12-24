# میزبان ابری رخش (لینک یک‌بارمصرف ۲۴ ساعته)

> **پیش‌فرض بیلد:** میزبان ابری و لینک یک‌بارمصرف تا اطلاع بعدی در بیلدهای معمولی
> خاموش است (`rakhsh.enableCloudHost` / `RAKHSH_ENABLE_CLOUD_HOST=true` آن را روشن می‌کند).
> پشتیبان‌گیری WebDAV روی سرور خودت همیشه فعال است.

رخش می‌تواند هر فایل تمام‌شده را روی سرور خودت آپلود کند و یک لینک عمومی یک‌بارمصرف
با اعتبار ۲۴ ساعت بسازد. سرور مرجع در `server/rakhsh_host.py` است؛ فقط با پایتون
استاندارد کار می‌کند (بدون وابستگی pip) و فایل‌ها را روی دیسک و لینک‌ها را در SQLite
نگه می‌دارد.

## چه چیزی لازم است؟

- یک سرور لینوکسی (VPS) با پایتون ۳.۹ یا بالاتر
- یک دامنه یا زیردامنه (مثلاً `dl.example.com`) که رکورد A/AAAA آن به سرور اشاره کند
- پورت ۸۰ و ۴۴۳ باز؛ خود سرور رخش فقط روی `127.0.0.1` گوش می‌دهد و HTTPS را nginx انجام می‌دهد

## ۱. نصب سرور

```bash
sudo useradd --system --home /var/lib/rakhsh-host --shell /usr/sbin/nologin rakhsh
sudo mkdir -p /opt/rakhsh-host /var/lib/rakhsh-host
sudo cp server/rakhsh_host.py /opt/rakhsh-host/rakhsh_host.py
sudo chown -R rakhsh:rakhsh /var/lib/rakhsh-host
sudo chmod +x /opt/rakhsh-host/rakhsh_host.py
```

کلید دسترسی (Bearer token) را بساز و فقط برای کاربر سرویس قابل خواندن نگه دار:

```bash
sudo sh -c 'umask 077; openssl rand -hex 24 > /etc/rakhsh-host.token'
sudo chown root:rakhsh /etc/rakhsh-host.token
```

## ۲. سرویس systemd

فایل `/etc/systemd/system/rakhsh-host.service`:

```ini
[Unit]
Description=Rakhsh one-time link host
After=network.target

[Service]
User=rakhsh
Group=rakhsh
EnvironmentFile=/etc/rakhsh-host.env
ExecStart=/usr/bin/python3 /opt/rakhsh-host/rakhsh_host.py \
  --data /var/lib/rakhsh-host \
  --host 127.0.0.1 \
  --port 8080 \
  --public-url https://dl.example.com \
  --max-file-mb 2048 \
  --cleanup-interval 120
Restart=on-failure
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ReadWritePaths=/var/lib/rakhsh-host
ProtectHome=true

[Install]
WantedBy=multi-user.target
```

فایل `/etc/rakhsh-host.env` (فقط ریشه و گروه `rakhsh` بخوانند):

```ini
RAKHSH_HOST_TOKEN=<همان کلید hex>
```

> توکن را در خط فرمان (`--token`) نده تا در `ps` دیده نشود؛ از همین `EnvironmentFile`
> استفاده کن. حداقل طول توکن ۱۶ کاراکتر است.

```bash
sudo chmod 640 /etc/rakhsh-host.env
sudo chown root:rakhsh /etc/rakhsh-host.env
sudo systemctl daemon-reload
sudo systemctl enable --now rakhsh-host
curl -s http://127.0.0.1:8080/api/v1/health
# {"ok": true, "service": "rakhsh-host", "version": "1.0.0"}
```

## ۳. nginx و HTTPS

`/etc/nginx/sites-available/rakhsh-host`:

```nginx
server {
    listen 80;
    server_name dl.example.com;

    # حجم هر فایل را با --max-file-mb سرور هماهنگ کن
    client_max_body_size 2048m;
    client_body_timeout 600s;
    send_timeout 600s;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_request_buffering off;   # آپلود مستقیم به دیسک، بدون کپی اضافه
        proxy_read_timeout 600s;
        proxy_send_timeout 600s;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

```bash
sudo ln -s /etc/nginx/sites-available/rakhsh-host /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d dl.example.com
```

اگر nginx پشت CDN/پروکسی دیگری است و می‌خواهی سرور IP واقعی کاربر را از هدرها بخواند،
`--trust-proxy-headers` را به `ExecStart` اضافه کن؛ در غیر این صورت آن را اضافه نکن.

## ۴. تنظیم در برنامه

در رخش: **تنظیمات ← میزبان ابری** (یا از صفحهٔ **رخش ویژه** یا کارت لینک ۲۴ ساعته در
صفحهٔ جزئیات):

- **آدرس میزبان:** `https://dl.example.com`
- **کلید دسترسی:** همان مقدار `RAKHSH_HOST_TOKEN`
- دکمهٔ **تست اتصال** باید پیام «اتصال به میزبان برقرار است» را نشان دهد.

بعد از آن، در صفحهٔ جزئیات هر دانلود تمام‌شده، کارت **لینک یک‌بارمصرف ۲۴ ساعته** دکمهٔ
ساخت لینک دارد (این قابلیت بخشی از اشتراک رخش ویژه است). لینک ساخته‌شده را می‌توانی
کپی یا با پیام‌رسان‌ها بفرستی.

## رفتار لینک‌ها

- لینک تا `ttlHours` (برنامه ۲۴ ساعت می‌فرستد؛ سقف سرور ۱۶۸ ساعت) معتبر است.
- با اولین دانلود کامل، فایل از دیسک پاک می‌شود و درخواست بعدی `410 Gone` می‌گیرد.
- لینک منقضی یا ناموجود هم `410 Gone` برمی‌گرداند.
- درخواست‌های `/api/v1/*` بدون Bearer درست `401` می‌گیرند.
- فایل‌های نیمه‌کارهٔ قدیمی و لینک‌های منقضی هر `cleanup-interval` ثانیه پاک‌سازی می‌شوند.

## پشتیبان‌گیری و نگهداری

- کل وضعیت در `/var/lib/rakhsh-host` است: `files/` (فایل‌ها) و `state.db` (لینک‌ها).
- فایل‌ها موقت‌اند؛ فقط `state.db` برای بازگردانی لینک‌ها اهمیت دارد.
- فضای دیسک را با `df -h` و تعداد لینک‌های فعال را در SQLite (`state.db`) ببین.
- برای تغییر توکن: `/etc/rakhsh-host.env` را عوض کن، `systemctl restart rakhsh-host` و
  مقدار جدید را در برنامه هم وارد کن.

## عیب‌یابی سریع

| نشانه | علت احتمالی |
|---|---|
| «اتصال برقرار نشد» | دامنه/HTTPS، باز نبودن ۸۰/۴۴۳ یا اجرا نبودن سرویس |
| «کلید دسترسی پذیرفته نشد» | توکن برنامه با `RAKHSH_HOST_TOKEN` یکی نیست |
| «حجم فایل بیشتر از ظرفیت» | `--max-file-mb` یا `client_max_body_size` کمتر از فایل است |
| `413` از nginx | `client_max_body_size` را بالا ببر |
| `502` از nginx | `systemctl status rakhsh-host` و لاگ `journalctl -u rakhsh-host` |
