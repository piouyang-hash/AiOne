param(
  [double]$Scale = 1,
  [int]$Port = 5789,
  [switch]$Reset,
  [switch]$Json,
  [string]$Clock = '',
  [string]$Date = '',
  [string]$Weekday = '',
  [string]$Weather = '',
  [string]$Persona = '',
  [string]$Profile = '',
  [double]$Ff = 0
)

# 主动消息引擎启动脚本
#   .\run.ps1                真实时间跑（1 现实秒 = 1 秒心智时间）
#   .\run.ps1 -Scale 300     倍速调试：1 现实秒 = 5 分钟心智时间
#   .\run.ps1 -Json          stdout 只输出 JSON 行（便于管道/程序读取）
#   .\run.ps1 -Reset         清空存档重新开始
#   .\run.ps1 -Reset -Clock 13:50 -Date 2026-12-25 -Weather snow   全新开始并指定时钟/日期(星期/季节)/天气
#   .\run.ps1 -Reset -Clock 13:50 -Weekday 6                      指定星期（0=周日…6=周六；与 -Date 二选一）
#   .\run.ps1 -Persona extrovert                                  切换人设（introvert/neutral/extrovert/aloof/clingy，也认中文名）
#   .\run.ps1 -Profile deepseek                                   切换角色档案（deepseek 男 / doubao 女，也认中文名；默认豆包）
#   .\run.ps1 -Scale 300 -Ff 11520 -Reset -Clock 00:00 -Date 2026-12-14   快进 8 天（不等待、不开 HTTP），之后跑 lifecheck 检查生活规律

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$nodeArgs = @((Join-Path $dir 'daemon.js'), "--scale=$Scale", "--port=$Port")
if ($Reset)   { $nodeArgs += '--reset' }
if ($Json)    { $nodeArgs += '--json' }
if ($Clock)   { $nodeArgs += "--clock=$Clock" }
if ($Date)    { $nodeArgs += "--date=$Date" }
if ($Weekday) { $nodeArgs += "--weekday=$Weekday" }
if ($Weather) { $nodeArgs += "--weather=$Weather" }
if ($Persona) { $nodeArgs += "--persona=$Persona" }
if ($Profile) { $nodeArgs += "--profile=$Profile" }
if ($Ff -gt 0) { $nodeArgs += "--ff=$([int]$Ff)" }
& node @nodeArgs