package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenEffectsTest {
    @Test fun birthdayGetsBalloons() = assertEquals(ScreenEffect.BALLOONS, ScreenEffects.forText("Happy birthday Riya!! 🎂"))
    @Test fun congratsGetsConfetti() = assertEquals(ScreenEffect.CONFETTI, ScreenEffects.forText("Congrats on the new job"))
    @Test fun festivalGetsConfetti() = assertEquals(ScreenEffect.CONFETTI, ScreenEffects.forText("Happy Holi to you and family"))
    @Test fun newYearGetsFireworks() = assertEquals(ScreenEffect.FIREWORKS, ScreenEffects.forText("Happy new year!"))
    @Test fun loveGetsHearts() = assertEquals(ScreenEffect.HEARTS, ScreenEffects.forText("love you ❤️"))
    @Test fun heartEmojiAloneGetsHearts() = assertEquals(ScreenEffect.HEARTS, ScreenEffects.forText("😍"))
    @Test fun ordinaryTextGetsNothing() = assertNull(ScreenEffects.forText("Running late, see you at 6"))
    @Test fun wordInsideAnotherWordDoesNotCount() = assertNull(ScreenEffects.forText("The glove you left is here"))
    @Test fun longTextGetsNothing() = assertNull(ScreenEffects.forText("Happy birthday " + "x".repeat(400)))
}
