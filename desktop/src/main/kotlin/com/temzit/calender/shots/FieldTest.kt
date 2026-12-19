package com.temzit.calender.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.temzit.calender.theme.CalTheme
import com.temzit.calender.theme.LightPalette
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

@Composable
private fun Variants() {
    val type = desktopType()
    CalTheme(colors = LightPalette, type = type) {
        Column(Modifier.fillMaxSize().background(Color(0xFFF7F7F9)).padding(16.dp)) {
            val style = CalTheme.type.body.copy(color = Color(0xFF1C1C1E))
            Text("مراجعة تصميم التطبيق — Text", style = style)
            BasicTextField(
                value = "مراجعة تصميم التطبيق — 1 decoration",
                onValueChange = {},
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(Color.Red),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner -> Box { inner() } },
            )
            BasicTextField(
                value = "مراجعة تصميم التطبيق — 2 plain",
                onValueChange = {},
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(Color.Red),
                modifier = Modifier.fillMaxWidth(),
            )
            BasicTextField(
                value = "مراجعة تصميم التطبيق — 3 height28",
                onValueChange = {},
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(Color.Red),
                modifier = Modifier.fillMaxWidth().height(28.dp),
            )
            BasicTextField(
                value = "مراجعة تصميم التطبيق — 4 lineHeight26",
                onValueChange = {},
                textStyle = style.copy(lineHeight = 26.sp),
                singleLine = true,
                cursorBrush = SolidColor(Color.Red),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

fun renderFieldTest(dir: File) {
    val scene = ImageComposeScene(width = 1080, height = 560, density = Density(3f)) { Variants() }
    dir.mkdirs()
    File(dir, "fieldtest.png").writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
    println("fieldtest written")
}
