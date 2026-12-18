Add-Type -AssemblyName System.Drawing

# 掌勺 1.9.1 图标：红底 + 白碗 + 汤 + 斜插的勺子（纯几何，无文字）
$root = "E:\prrj\掌勺\android\res"

function New-RoundedPath([single]$x,[single]$y,[single]$w,[single]$h,[single]$r){
  $p = New-Object System.Drawing.Drawing2D.GraphicsPath
  $d = $r*2
  $p.AddArc($x, $y, $d, $d, 180, 90)
  $p.AddArc($x+$w-$d, $y, $d, $d, 270, 90)
  $p.AddArc($x+$w-$d, $y+$h-$d, $d, $d, 0, 90)
  $p.AddArc($x, $y+$h-$d, $d, $d, 90, 90)
  $p.CloseFigure()
  return $p
}

function Draw-Mark($g, [single]$box, [single]$cx, [single]$cy, [single]$scale){
  $S = $box * $scale
  $ox = $cx - $S/2
  $oy = $cy - $S/2
  $fx = { param($u) $ox + $u*$S }
  $fy = { param($v) $oy + $v*$S }
  $white = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255,255,255,255))
  $rimY = 0.625

  # 碗身
  $bowl = New-Object System.Drawing.Drawing2D.GraphicsPath
  $x1 = & $fx 0.145; $x2 = & $fx 0.855; $yb = & $fy $rimY
  $bowl.AddLine($x1, $yb, $x2, $yb)
  $bowl.AddBezier($x2, $yb, (& $fx 0.82), (& $fy 0.885), (& $fx 0.63), (& $fy 0.872), (& $fx 0.5), (& $fy 0.872))
  $bowl.AddBezier((& $fx 0.5), (& $fy 0.872), (& $fx 0.37), (& $fy 0.872), (& $fx 0.18), (& $fy 0.885), $x1, $yb)
  $bowl.CloseFigure()
  $g.FillPath($white, $bowl)

  # 汤（叠在碗口内侧，裁在碗形里）
  $soup = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255,130,14,6))
  $st = $g.Save()
  $g.SetClip($bowl)
  $g.FillEllipse($soup, (& $fx 0.165), (& $fy ($rimY - 0.006)), (0.67*$S), (0.115*$S))
  $g.Restore($st)

  # 圈足
  $foot = New-RoundedPath (& $fx 0.405) (& $fy 0.852) (0.19*$S) (0.055*$S) ([single](0.027*$S))
  $g.FillPath($white, $foot)

  # 勺子：柄 + 勺头（同一条轴线，看着是一整只）
  $penW = [single](0.085*$S)
  $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::White), $penW
  $pen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
  $pen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
  $g.DrawLine($pen, (& $fx 0.375), (& $fy 0.470), (& $fx 0.715), (& $fy 0.145))
  $state = $g.Save()
  $g.TranslateTransform((& $fx 0.360), (& $fy 0.487))
  $g.RotateTransform(-43)
  $hw = 0.165*$S; $hh = 0.238*$S
  $g.FillEllipse($white, -$hw/2, -$hh/2, $hw, $hh)
  $g.Restore($state)

  # 汤面一道细高光，别太满
  $shine = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(70,255,255,255))
  $g.FillEllipse($shine, (& $fx 0.27), (& $fy ($rimY + 0.020)), (0.20*$S), (0.028*$S))

  $white.Dispose(); $soup.Dispose(); $pen.Dispose(); $bowl.Dispose(); $foot.Dispose(); $shine.Dispose()
}

function Render-Full([int]$px, [string]$path, [bool]$round){
  $bmp = New-Object System.Drawing.Bitmap $px, $px
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'
  $g.InterpolationMode = 'HighQualityBicubic'
  $g.PixelOffsetMode = 'HighQuality'
  $g.Clear([System.Drawing.Color]::Transparent)

  $rect = New-Object System.Drawing.RectangleF 0,0,$px,$px
  if($round){
    $clip = New-Object System.Drawing.Drawing2D.GraphicsPath
    $clip.AddEllipse(0,0,$px,$px)
    $g.SetClip($clip)
  } else {
    $clip = New-RoundedPath 0 0 $px $px ([single]($px*0.225))
    $g.SetClip($clip)
  }
  $c1 = [System.Drawing.Color]::FromArgb(255,244,88,62)
  $c2 = [System.Drawing.Color]::FromArgb(255,160,20,11)
  $br = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, $c1, $c2, 70.0
  $g.FillRectangle($br, $rect)

  $glow = New-Object System.Drawing.Drawing2D.GraphicsPath
  $glow.AddEllipse((-0.35*$px), (-0.6*$px), (1.7*$px), (1.15*$px))
  $gb = New-Object System.Drawing.Drawing2D.PathGradientBrush $glow
  $gb.CenterColor = [System.Drawing.Color]::FromArgb(46,255,255,255)
  $gb.SurroundColors = @([System.Drawing.Color]::FromArgb(0,255,255,255))
  $g.FillPath($gb, $glow)

  Draw-Mark $g $px ($px/2) ($px*0.50) 0.88

  $g.Dispose()
  $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
  $bmp.Dispose()
}

function Render-Fore([int]$px, [string]$path){
  $bmp = New-Object System.Drawing.Bitmap $px, $px
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'
  $g.InterpolationMode = 'HighQualityBicubic'
  $g.Clear([System.Drawing.Color]::Transparent)
  Draw-Mark $g $px ($px/2) ($px*0.50) 0.60
  $g.Dispose()
  $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
  $bmp.Dispose()
}

$sizes = @{ 'mdpi'=48; 'hdpi'=72; 'xhdpi'=96; 'xxhdpi'=144; 'xxxhdpi'=192 }
$fsizes = @{ 'mdpi'=108; 'hdpi'=162; 'xhdpi'=216; 'xxhdpi'=324; 'xxxhdpi'=432 }
foreach($k in $sizes.Keys){
  $d = Join-Path $root "mipmap-$k"
  Render-Full $sizes[$k] (Join-Path $d 'ic_launcher.png') $false
  Render-Full $sizes[$k] (Join-Path $d 'ic_launcher_round.png') $true
  Render-Fore $fsizes[$k] (Join-Path $d 'ic_launcher_foreground.png')
}
Render-Full 512 (Join-Path $root 'drawable-nodpi\splash_logo.png') $false
Write-Output "icons done"