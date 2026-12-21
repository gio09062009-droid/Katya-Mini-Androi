package com.gio.katyamini

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.consume
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset

private val Background = Color(0xFF10121A)
private val Panel = Color(0xFF1B1F2B)
private val Violet = Color(0xFF9B8AFB)
private val TextMain = Color(0xFFF4F2FF)
private val TextMuted = Color(0xFFA6A9B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KatyaMiniApp() }
    }
}

private enum class KatyaMood { IDLE, HAPPY, SLEEPY, DANCE }

@Composable
private fun KatyaMiniApp() {
    var mood by remember { mutableStateOf(KatyaMood.IDLE) }
    var message by remember { mutableStateOf("Holis. Soy Katya Mini ✨") }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val movement = rememberInfiniteTransition(label = "katya-idle")
    val bob by movement.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle-bob"
    )

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("KATYA MINI", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("Tu pequeña compañera", color = TextMuted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("0.1.0", color = TextMuted, fontSize = 11.sp)
                }

                Spacer(Modifier.height(22.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Panel),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(width = 270.dp, height = 300.dp)
                                .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
                                .graphicsLayer {
                                    translationY = if (mood == KatyaMood.SLEEPY) 8f else bob
                                    rotationZ = if (mood == KatyaMood.DANCE) 4f else 0f
                                    scaleX = if (mood == KatyaMood.DANCE) 1.025f else 1f
                                    scaleY = if (mood == KatyaMood.DANCE) 0.975f else 1f
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        dragOffset = Offset(
                                            x = (dragOffset.x + dragAmount.x).coerceIn(-70f, 70f),
                                            y = (dragOffset.y + dragAmount.y).coerceIn(-45f, 45f)
                                        )
                                    }
                                }
                                .clickable {
                                    mood = KatyaMood.HAPPY
                                    message = "¡Eeeh! ¿Me llamaste? 💜"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            KatyaChibi(mood = mood)
                        }

                        Surface(
                            color = Color(0xFF29263D),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                message,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                color = TextMain,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text("HACÉ QUE KATYA REACCIONE", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MoodButton("Saludar", Modifier.weight(1f)) {
                        mood = KatyaMood.HAPPY
                        message = "¡Holis! ¿Qué hacemos hoy? ✨"
                    }
                    MoodButton("Bailar", Modifier.weight(1f)) {
                        mood = KatyaMood.DANCE
                        message = "¡Música, música! ♪"
                    }
                    MoodButton("Dormir", Modifier.weight(1f)) {
                        mood = KatyaMood.SLEEPY
                        message = "Zzz... despertame cuando me necesites."
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        mood = KatyaMood.IDLE
                        dragOffset = Offset.Zero
                        message = "Holis. Soy Katya Mini ✨"
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Violet),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Volver al estado normal", color = Color(0xFF171426))
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    "Podés tocar a Katya o arrastrarla un poquito. La ventana flotante sobre otras apps llegará en otra etapa con permiso de Android.",
                    color = TextMuted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun MoodButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF303449)),
        shape = RoundedCornerShape(13.dp)
    ) {
        Text(label, color = TextMain, fontSize = 12.sp)
    }
}

@Composable
private fun KatyaChibi(mood: KatyaMood) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val sx = size.width / 270f
        val sy = size.height / 300f
        translate(left = 0f, top = 0f) {
            // Hoodie body
            drawOval(
                color = Color(0xFF6555A7),
                topLeft = androidx.compose.ui.geometry.Offset(64f * sx, 176f * sy),
                size = androidx.compose.ui.geometry.Size(142f * sx, 112f * sy)
            )
            drawRoundRect(
                color = Color(0xFF8A78D7),
                topLeft = androidx.compose.ui.geometry.Offset(79f * sx, 191f * sy),
                size = androidx.compose.ui.geometry.Size(112f * sx, 89f * sy),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(34f * sx, 34f * sy)
            )
            // Cat ears on hoodie
            val leftEar = Path().apply {
                moveTo(83f * sx, 195f * sy)
                lineTo(76f * sx, 151f * sy)
                lineTo(116f * sx, 181f * sy)
                close()
            }
            val rightEar = Path().apply {
                moveTo(187f * sx, 195f * sy)
                lineTo(195f * sx, 151f * sy)
                lineTo(157f * sx, 181f * sy)
                close()
            }
            drawPath(leftEar, Color(0xFF7868C6))
            drawPath(rightEar, Color(0xFF7868C6))
            // Face
            drawOval(
                color = Color(0xFFFFE4D9),
                topLeft = androidx.compose.ui.geometry.Offset(57f * sx, 35f * sy),
                size = androidx.compose.ui.geometry.Size(156f * sx, 164f * sy)
            )
            // Hair cap and side locks
            val hair = Path().apply {
                moveTo(59f * sx, 112f * sy)
                cubicTo(43f * sx, 43f * sy, 87f * sx, 13f * sy, 137f * sx, 20f * sy)
                cubicTo(190f * sx, 12f * sy, 225f * sx, 58f * sy, 210f * sx, 122f * sy)
                cubicTo(190f * sx, 91f * sy, 177f * sx, 81f * sy, 151f * sx, 76f * sy)
                cubicTo(119f * sx, 111f * sy, 88f * sx, 111f * sy, 59f * sx, 112f * sy)
                close()
            }
            drawPath(hair, Color(0xFF8068D8))
            drawOval(Color(0xFF8068D8), androidx.compose.ui.geometry.Offset(48f * sx, 91f * sy), androidx.compose.ui.geometry.Size(36f * sx, 91f * sy))
            drawOval(Color(0xFF8068D8), androidx.compose.ui.geometry.Offset(187f * sx, 91f * sy), androidx.compose.ui.geometry.Size(36f * sx, 91f * sy))
            // Hair shine
            drawOval(Color(0xFFB7A9FF), androidx.compose.ui.geometry.Offset(93f * sx, 30f * sy), androidx.compose.ui.geometry.Size(44f * sx, 9f * sy))
            // Eyes
            val eyeY = if (mood == KatyaMood.SLEEPY) 119f else 113f
            if (mood == KatyaMood.SLEEPY) {
                drawLine(Color(0xFF47334C), androidx.compose.ui.geometry.Offset(91f * sx, eyeY * sy), androidx.compose.ui.geometry.Offset(111f * sx, eyeY * sy), 4f * sx)
                drawLine(Color(0xFF47334C), androidx.compose.ui.geometry.Offset(157f * sx, eyeY * sy), androidx.compose.ui.geometry.Offset(177f * sx, eyeY * sy), 4f * sx)
            } else {
                drawOval(Color(0xFF45334E), androidx.compose.ui.geometry.Offset(88f * sx, eyeY * sy), androidx.compose.ui.geometry.Size(18f * sx, 29f * sy))
                drawOval(Color(0xFF45334E), androidx.compose.ui.geometry.Offset(154f * sx, eyeY * sy), androidx.compose.ui.geometry.Size(18f * sx, 29f * sy))
                drawCircle(Color.White, 3.5f * sx, androidx.compose.ui.geometry.Offset(96f * sx, (eyeY + 7f) * sy))
                drawCircle(Color.White, 3.5f * sx, androidx.compose.ui.geometry.Offset(162f * sx, (eyeY + 7f) * sy))
            }
            // Blush and mouth
            drawOval(Color(0xFFFFB4B8).copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(69f * sx, 139f * sy), androidx.compose.ui.geometry.Size(22f * sx, 10f * sy))
            drawOval(Color(0xFFFFB4B8).copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(169f * sx, 139f * sy), androidx.compose.ui.geometry.Size(22f * sx, 10f * sy))
            if (mood == KatyaMood.HAPPY || mood == KatyaMood.DANCE) {
                drawArc(Color(0xFF9B596B), 10f, 160f, false, androidx.compose.ui.geometry.Offset(119f * sx, 139f * sy), androidx.compose.ui.geometry.Size(25f * sx, 17f * sy), style = Stroke(width = 2.5f * sx))
            } else {
                drawLine(Color(0xFF9B596B), androidx.compose.ui.geometry.Offset(128f * sx, 149f * sy), androidx.compose.ui.geometry.Offset(140f * sx, 149f * sy), 2.5f * sx)
            }
            // Hair clip
            drawRoundRect(
                color = Color(0xFFFFD36E),
                topLeft = androidx.compose.ui.geometry.Offset(174f * sx, 52f * sy),
                size = androidx.compose.ui.geometry.Size(24f * sx, 8f * sy),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * sx)
            )
            // Hoodie strings
            drawLine(Color(0xFFE1D9FF), androidx.compose.ui.geometry.Offset(117f * sx, 211f * sy), androidx.compose.ui.geometry.Offset(113f * sx, 238f * sy), 2f * sx)
            drawLine(Color(0xFFE1D9FF), androidx.compose.ui.geometry.Offset(153f * sx, 211f * sy), androidx.compose.ui.geometry.Offset(157f * sx, 238f * sy), 2f * sx)
            if (mood == KatyaMood.DANCE) {
                drawLine(Color(0xFFFFD36E), androidx.compose.ui.geometry.Offset(36f * sx, 84f * sy), androidx.compose.ui.geometry.Offset(22f * sx, 68f * sy), 4f * sx)
                drawLine(Color(0xFFFFD36E), androidx.compose.ui.geometry.Offset(231f * sx, 85f * sy), androidx.compose.ui.geometry.Offset(247f * sx, 68f * sy), 4f * sx)
            }
        }
    }
}
