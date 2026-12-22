$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Storage.StorageFile,Windows.Storage,ContentType=WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStream,Windows.Storage.Streams,ContentType=WindowsRuntime]
$null = [Windows.Graphics.Imaging.BitmapDecoder,Windows.Graphics.Imaging,ContentType=WindowsRuntime]
$null = [Windows.Media.Ocr.OcrEngine,Windows.Foundation,ContentType=WindowsRuntime]
$null = [Windows.Media.FaceAnalysis.FaceDetector,Windows.Media.FaceAnalysis,ContentType=WindowsRuntime]
$method = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1
function Wait-DiskGramPhotoOperation($operation, [Type]$type) {
    $task = $method.MakeGenericMethod($type).Invoke($null,@($operation))
    $task.GetAwaiter().GetResult()
}
$file = Wait-DiskGramPhotoOperation ([Windows.Storage.StorageFile]::GetFileFromPathAsync($env:DG_PHOTO)) ([Windows.Storage.StorageFile])
$stream = Wait-DiskGramPhotoOperation ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
try {
    $decoder = Wait-DiskGramPhotoOperation ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
    $transform = [Windows.Graphics.Imaging.BitmapTransform]::new()
    $scale = [Math]::Min(1.0,2048.0/[Math]::Max($decoder.PixelWidth,$decoder.PixelHeight))
    $transform.ScaledWidth = [Math]::Max(1.0,[Math]::Round($decoder.PixelWidth*$scale))
    $transform.ScaledHeight = [Math]::Max(1.0,[Math]::Round($decoder.PixelHeight*$scale))
    $op = $decoder.GetSoftwareBitmapAsync([Windows.Graphics.Imaging.BitmapPixelFormat]::Bgra8,[Windows.Graphics.Imaging.BitmapAlphaMode]::Ignore,$transform,[Windows.Graphics.Imaging.ExifOrientationMode]::RespectExifOrientation,[Windows.Graphics.Imaging.ColorManagementMode]::DoNotColorManage)
    $image = Wait-DiskGramPhotoOperation $op ([Windows.Graphics.Imaging.SoftwareBitmap])
    try {
        $gray = [Windows.Graphics.Imaging.SoftwareBitmap]::Convert($image,[Windows.Graphics.Imaging.BitmapPixelFormat]::Gray8)
        $faces = Wait-DiskGramPhotoOperation ([Windows.Media.FaceAnalysis.FaceDetector]::CreateAsync()) ([Windows.Media.FaceAnalysis.FaceDetector])
        $items = @(Wait-DiskGramPhotoOperation ($faces.DetectFacesAsync($gray)) ([System.Collections.Generic.IList[Windows.Media.FaceAnalysis.DetectedFace]]))
        Write-Output ("Rostos detectados " + $items.Count)
    } catch { Write-Output "Detector de rostos indisponivel" }
    $ocr = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages()
    if ($null -ne $ocr) {
        $result = Wait-DiskGramPhotoOperation ($ocr.RecognizeAsync($image)) ([Windows.Media.Ocr.OcrResult])
        Write-Output $result.Text
    } else { Write-Output 'OCR indisponivel para o idioma instalado' }
} finally {
    if ($gray) { $gray.Dispose() }
    if ($image) { $image.Dispose() }
    $stream.Dispose()
}
