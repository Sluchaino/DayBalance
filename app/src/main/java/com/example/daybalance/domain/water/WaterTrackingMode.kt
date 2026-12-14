package com.example.daybalance.domain.water

/**
 * The mode chosen during the initial setup. It is persisted independently of the
 * daily goal history: observation mode deliberately has no goal until the
 * observation is completed by a later feature.
 */
enum class WaterTrackingMode {
    GOAL,
    OBSERVATION,
}
