package com.example.ui.i18n

import androidx.compose.runtime.Immutable
import com.example.data.model.AppLanguage

/**
 * Dedicated localized string bundle for the unified Home Aura Greeting Hub and
 * new-audio reminder messages. Kept separate from [SonvaProStrings] so the latter
 * stays well below the JVM 255-parameter constructor/copy limit.
 */
@Immutable
data class AuraHubStrings(
  val indicatorLabel: String,
  val headerTitle: String,
  val typeMusic: String,
  val typeVideo: String,
  val typeSound: String,
  val typeNewArrival: String,
  val typeNewArrivalsFmt: String,
  val typeReminder: String,
  val newArrivalSingleBodyFmt: String,
  val newArrivalGroupBodyFmt: String,
  val reminderSingleBody: String,
  val reminderGroupBodyFmt: String,
  val playNowBtn: String,
  val openProfileBtn: String,
)

private val ArabicAuraHubStrings = AuraHubStrings(
  indicatorLabel = "أورا",
  headerTitle = "مركز مقترحات أورا",
  typeMusic = "موسيقى",
  typeVideo = "فيديو",
  typeSound = "صوت",
  typeNewArrival = "أغنية جديدة",
  typeNewArrivalsFmt = "%d أغاني جديدة",
  typeReminder = "تذكير",
  newArrivalSingleBodyFmt = "أُضيفت «%s» إلى مكتبتك الآن. هل ترغب في الاستماع إليها؟",
  newArrivalGroupBodyFmt = "أُضيفت %d مقاطع جديدة إلى مكتبتك، منها «%s». استمع إليها الآن.",
  reminderSingleBody = "هل تذكر هذه الأغنية؟ أضفتها إلى مكتبتك منذ فترة، لكنك لم تمنحها فرصة الاستماع بعد. ربما حان وقت اكتشافها؟",
  reminderGroupBodyFmt = "هل تذكر هذه الأغاني؟ أضفت %d مقاطع إلى مكتبتك منذ فترة، لكنك لم تمنحها فرصة الاستماع بعد. ربما حان وقت اكتشافها؟",
  playNowBtn = "تشغيل",
  openProfileBtn = "ملف أورا",
)

private val EnglishAuraHubStrings = AuraHubStrings(
  indicatorLabel = "Aura",
  headerTitle = "Aura Suggestions",
  typeMusic = "Music",
  typeVideo = "Video",
  typeSound = "Sound",
  typeNewArrival = "New Track",
  typeNewArrivalsFmt = "%d New Tracks",
  typeReminder = "Reminder",
  newArrivalSingleBodyFmt = "“%s” was just added to your library. Want to listen now?",
  newArrivalGroupBodyFmt = "%d new tracks were added to your library, including “%s”. Listen now.",
  reminderSingleBody = "Remember this song? You added it to your library a while ago, but haven't given it a listen yet. Maybe it's time to discover it?",
  reminderGroupBodyFmt = "Remember these songs? You added %d tracks to your library a while ago, but haven't given them a listen yet. Maybe it's time to discover them?",
  playNowBtn = "Play",
  openProfileBtn = "Aura Profile",
)

private val FrenchAuraHubStrings = AuraHubStrings(
  indicatorLabel = "Aura",
  headerTitle = "Suggestions Aura",
  typeMusic = "Musique",
  typeVideo = "Vidéo",
  typeSound = "Son",
  typeNewArrival = "Nouveau titre",
  typeNewArrivalsFmt = "%d nouveaux titres",
  typeReminder = "Rappel",
  newArrivalSingleBodyFmt = "« %s » vient d'être ajouté à votre bibliothèque. Envie de l'écouter ?",
  newArrivalGroupBodyFmt = "%d nouveaux titres ont été ajoutés, dont « %s ». Écoutez-les maintenant.",
  reminderSingleBody = "Vous souvenez-vous de ce morceau ? Vous l'avez ajouté il y a quelque temps sans encore l'écouter. C'est peut-être le moment de le découvrir ?",
  reminderGroupBodyFmt = "Vous souvenez-vous de ces morceaux ? Vous en avez ajouté %d il y a quelque temps sans encore les écouter. C'est peut-être le moment de les découvrir ?",
  playNowBtn = "Lire",
  openProfileBtn = "Profil Aura",
)

fun auraHubStringsFor(language: AppLanguage): AuraHubStrings = when (language) {
  AppLanguage.AR -> ArabicAuraHubStrings
  AppLanguage.EN -> EnglishAuraHubStrings
  AppLanguage.FR -> FrenchAuraHubStrings
}

val SonvaStrings.auraHub: AuraHubStrings
  get() = when {
    greetingHello == "أهلاً" -> ArabicAuraHubStrings
    greetingHello == "Bonjour" -> FrenchAuraHubStrings
    else -> EnglishAuraHubStrings
  }
