# 0004: English UI, one strings file

Date: 2026-12-10
Status: Accepted

## Context
Magnus wants all UI text in English, and the first prototype felt cluttered.

## Decision
All user-visible text is English and lives in `res/values/strings.xml`. No hardcoded strings in composables. Visual style follows Refined Futurism tokens with a neutral primary button and blue accent.

## Why
One place to change copy keeps wording consistent, and a later translation stays possible.
