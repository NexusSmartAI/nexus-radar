/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * Whether the car drives backwards, as far as the player tells it. Android itself does not know it, so it is UNKNOWN unless
 * the app around Radar can read it.
 */
public enum Reversing { YES, NO, UNKNOWN }
