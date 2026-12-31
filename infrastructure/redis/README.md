# Sprint 10 — local Redis (Windows 11 / WSL2)
Redis is optional infrastructure; never expose port 6379 to the public network.
MySQL remains the system of record. Kafka remains the event transport. No Docker required.

## Install
In an elevated Windows PowerShell:
```powershell
wsl --status
wsl -l -v
# Only if not installed:
wsl --install -d Ubuntu
# Restart Windows when prompted; then open Ubuntu, create its Linux account.
wsl -l -v
# If Ubuntu is on WSL 1:
wsl --set-version Ubuntu 2
```
Use the actual distro name from wsl -l -v, e.g. Ubuntu-24.04. Open Ubuntu:
```bash
sudo apt update
sudo apt install -y lsb-release curl gpg
curl -fsSL https://packages.redis.io/gpg | sudo gpg --dearmor -o /usr/share/keyrings/redis-archive-keyring.gpg
sudo chmod 644 /usr/share/keyrings/redis-archive-keyring.gpg
echo "deb [signed-by=/usr/share/keyrings/redis-archive-keyring.gpg] https://packages.redis.io/deb $(lsb_release -cs) main" | sudo tee /etc/apt/sources.list.d/redis.list
sudo apt update
apt-cache policy redis
sudo apt install -y redis
redis-server --version
redis-cli --version
```
Select the currently maintained stable version offered by the official Redis APT repository for the installed Ubuntu release.
The code needs only GET/SET with expiry and standard Redis commands, supported by Redis 7 and 8; use the maintained Redis 8 stable series if available.
Do not silently install an old unofficial Windows executable. Alternative: a dedicated local Linux VM with a restricted host-only connection or a managed Redis service with private networking/TLS. Those alternatives require explicit connection/security adjustments.
Source: https://redis.io/docs/latest/operate/oss_and_stack/install/install-redis/install-redis-on-linux/ and https://learn.microsoft.com/windows/wsl/install

## Configure
Back up the installed configuration before editing; do not replace the distribution's entire configuration:
```bash
sudo cp /etc/redis/redis.conf /etc/redis/redis.conf.before-sprint10
sudo nano /etc/redis/redis.conf
```
Find/modify the relevant existing directives (avoid duplicate active directives). See redis.conf.example.
- bind 127.0.0.1 ::1 — loopback only (if IPv6 unsupported, use just 127.0.0.1).
- port 6379 — default client port.
- protected-mode yes — safeguards accidental open access; not a replacement for network isolation/authentication.
- maxmemory 128mb — approximate Redis data memory budget; process overhead can be higher.
- maxmemory-policy allkeys-lru — approximates least-recently-used eviction under memory pressure. Any key may be evicted; only use this instance as a dedicated cache.
- save "" — disable RDB snapshots for disposable cache.
- appendonly no — disable AOF. A restart can empty the cache without losing MySQL business data.
- Optional requirepass configured in private local config (not committed). Prefer ACL users/TLS for non-local production. This guide uses default Redis user locally; never reuse JWT or DB passwords.
```bash
sudo service redis-server restart
sudo service redis-server status
redis-cli PING
redis-cli INFO memory
redis-cli CONFIG GET maxmemory
redis-cli CONFIG GET maxmemory-policy
ss -lnt | grep 6379
```
Expected PONG, loopback-only sockets. If using systemd, sudo systemctl start|stop|restart|status redis-server works.
Start/stop respectively: sudo service redis-server start / sudo service redis-server stop.
If Redis was already in use by another application, do not change its configuration; use a dedicated instance instead.

From Windows:
```powershell
Test-NetConnection 127.0.0.1 -Port 6379
wsl -d Ubuntu -- redis-cli PING
```
The Windows TCP test must show True; WSL usually forwards localhost. If false, check distro running, Redis sockets and WSL settings; update WSL with wsl --update and restart WSL only when safe. Do not bind Redis to 0.0.0.0 or open Windows firewall to the LAN.
If using password authentication, use private environment variable REDIS_PASSWORD for Product Service. For CLI in Ubuntu use read -rs REDISCLI_AUTH; export REDISCLI_AUTH, then unset REDISCLI_AUTH afterwards. For PowerShell smoke script pass REDISCLI_AUTH through WSLENV (see guide) or run CLI commands individually with authenticated WSL shell.

## CLI practice
In Ubuntu run redis-cli; all keys are disposable. Use a unique learn:s10:<suffix>: prefix if sharing a development instance.
```redis
PING
SET learn:s10:tv "LG TV"
GET learn:s10:tv
EXISTS learn:s10:tv
EXPIRE learn:s10:tv 60
TTL learn:s10:tv
PTTL learn:s10:tv
SETEX learn:s10:price 60 25000
MGET learn:s10:tv learn:s10:price
INCR learn:s10:views
HSET learn:s10:product name "LG TV" price 25000
HGET learn:s10:product name
HGETALL learn:s10:product
LPUSH learn:s10:recent TV AC
LRANGE learn:s10:recent 0 -1
SADD learn:s10:brands LG Samsung LG
SMEMBERS learn:s10:brands
ZADD learn:s10:rank 15 TV 8 AC
ZRANGE learn:s10:rank 0 -1 WITHSCORES
XADD learn:s10:events * event ProductViewed
XRANGE learn:s10:events - +
TYPE learn:s10:product
SCAN 0 MATCH learn:s10:* COUNT 100
INFO memory
INFO stats
DBSIZE
MEMORY USAGE learn:s10:product
DEL learn:s10:tv learn:s10:price learn:s10:views learn:s10:product learn:s10:recent learn:s10:brands learn:s10:rank learn:s10:events
```
Strings store serialized DTOs; hashes represent fields; lists ordered sequences; sets unique members; sorted sets ranked scores; streams append-only records (not our Kafka replacement).
SCAN returns a cursor; repeat until cursor 0. Never use FLUSHDB/FLUSHALL or KEYS for this work.
TTL >0 = seconds remaining; 0 may mean sub-second lifetime; -1 no expiry; -2 absent. PTTL uses milliseconds.
INFO stats is server-wide; application cache counters are scoped to Product Service.

## Isolated real Redis integration tests
Run a second temporary instance in Ubuntu. Ensure 6380 is unused; do not point tests at port 6379.
```bash
redis-server --bind 127.0.0.1 --port 6380 --protected-mode yes --save "" --appendonly no --maxmemory 64mb --maxmemory-policy allkeys-lru
```
Leave that terminal running. In Windows:
```powershell
Test-NetConnection 127.0.0.1 -Port 6380
$env:PRODUCT_REDIS_TEST='true'
$env:PRODUCT_REDIS_TEST_PORT='6380'
mvn -f product-service/pom.xml "-Dtest=ProductRedisIntegrationTest" test
Remove-Item Env:PRODUCT_REDIS_TEST,Env:PRODUCT_REDIS_TEST_PORT -ErrorAction SilentlyContinue
```
The test uses H2 plus real Redis, randomly named test namespace and four-second TTL. No shared DB flush. Terminate the dedicated standalone server with Ctrl+C in its own Ubuntu terminal.
Default Maven tests do not require 6379/6380. Opt-in tests are skipped unless explicitly enabled.

## Troubleshooting
- NOAUTH: use configured Redis password; do not disable auth on a shared instance.
- Connection refused: confirm service status, PING, both WSL and Windows port tests.
- Cache remains empty: verify PRODUCT_CACHE_ENABLED=true on Product *process*, actual config, eligible public GET, metrics, current generation and prefix. Restart Product after environment changes.
- Product health UP with Redis down is intentional. Redis cache errors/fallback are separate metrics.
- Old generations still appear in SCAN: expected; they're unreachable and expire automatically.
- No external Redis binaries/data belong in the repository.
