package com.swishai.mobile

import android.content.Intent
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class SwishTrainingModule : Module() {
    override fun definition() = ModuleDefinition {
        Name("SwishTraining")
        Events("onTrainingReturn")

        AsyncFunction("initialize") {
            val context = requireNotNull(appContext.reactContext)
            TrainingStore(context).use { store ->
                store.writableDatabase
                store.recoverInterrupted()
                store.purgeExpired(System.currentTimeMillis())
            }
            TrainingCleanupJob.schedule(context)
            mapOf(
                "databaseDirectory" to requireNotNull(context.getDatabasePath("training.db").parent),
                "videoDirectory" to android.net.Uri.fromFile(java.io.File(context.filesDir, "training-videos")).toString()
            )
        }

        AsyncFunction("startTraining") { playerId: Long, shots: Int, made: Int, seconds: Int, all: Boolean, trackCourt: Boolean ->
            val activity = requireNotNull(appContext.currentActivity) { "畫面尚未就緒" }
            TrainingGoal(shots, made, seconds, all)
            TrainingStore(activity).use { store ->
                require(store.players().any { it.id() == playerId }) { "請先選擇球員" }
            }
            activity.startActivity(Intent(activity, MainActivity::class.java).apply {
                putExtra("player_id", playerId)
                putExtra("goal_shots", shots)
                putExtra("goal_made", made)
                putExtra("goal_seconds", seconds)
                putExtra("goal_all", all)
                putExtra("track_court", trackCourt)
            })
        }.runOnQueue(Queues.MAIN)

        OnActivityEntersForeground { sendEvent("onTrainingReturn") }
    }
}
