# 0001: Native Kotlin with Compose and Media3

Date: 2026-12-10
Status: Accepted

## Context
The app must play long audio reliably in the background, show on the lock screen, Bluetooth buttons, Android Auto and a widget.

## Decision
Native Android in Kotlin, Jetpack Compose for UI, Media3 ExoPlayer with a MediaSessionService for playback.

## Why
Media3 gives Android Auto, notification, widget and Bluetooth control from one session. Cross-platform stacks add a layer exactly where background audio is most fragile. Only Android is needed.
