package com.rawr.camera.ui.icons.outlined

import androidx.compose.ui.graphics.vector.ImageVector
import com.rawr.camera.ui.icons.Icons
import com.rawr.camera.ui.icons.materialIcon
import com.rawr.camera.ui.icons.materialPath

/** Lightning bolt (the Material "flash on" shape). */
public val Icons.Outlined.FlashOn: ImageVector
    get() {
        if (_flashOn != null) {
            return _flashOn!!
        }
        _flashOn = materialIcon(name = "Outlined.FlashOn") {
            materialPath {
                moveTo(7.0f, 2.0f)
                verticalLineToRelative(11.0f)
                horizontalLineToRelative(3.0f)
                verticalLineToRelative(9.0f)
                lineToRelative(7.0f, -12.0f)
                horizontalLineToRelative(-4.0f)
                lineToRelative(4.0f, -8.0f)
                close()
            }
        }
        return _flashOn!!
    }

private var _flashOn: ImageVector? = null
