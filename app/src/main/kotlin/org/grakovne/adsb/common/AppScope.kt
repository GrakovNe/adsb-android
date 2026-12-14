package org.grakovne.adsb.common

import javax.inject.Qualifier

/** The application-lifetime [kotlinx.coroutines.CoroutineScope]. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope
