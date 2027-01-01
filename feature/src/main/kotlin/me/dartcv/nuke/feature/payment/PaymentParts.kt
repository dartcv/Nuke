package me.dartcv.nuke.feature.payment

import java.math.BigDecimal

/** An amount in fen as yuan. */
internal fun yuan(fen: Long): String = BigDecimal.valueOf(fen, 2).toPlainString()
