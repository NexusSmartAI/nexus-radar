/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
/**
 * The features, their conditions and the alerts. All numbers are in {@link com.hadesvault.radar.core.feature.Thresholds}.
 *
 * <p>For every feature: the view must be confirmed by the user, the speed must fit
 * ({@link com.hadesvault.radar.core.feature.FeatureId}), and a finding must last for some time. Followed objects must be
 * confirmed by several pictures. Silence never means that the way is clear; no text or sign says so.
 *
 * <pre>
 * Feature          Reports when                                             Level
 * CLOSE_OBJECTS    object in the zone, by size, growth and kind             notice to danger; standing vehicles around
 *                                                                           the standing car only notice
 *                  top view: any object except the own car                  person, animal, cycle warning; vehicle notice
 * CROSS_TRAFFIC    moves sideways into the zone within 3 s, without the     warning; large and within 1 s danger
 *                  turning of the own car; only with "reversing" chosen
 * CLOSING_IN       on the own way, grows to both sides, reached in 3 s,     warning; emergency braking or under 0.8 s
 *                  and more than ordinary braking would be needed           danger
 * DOOR_OPENING     vehicle or cycle comes nearer to the standing car        notice; with "parking" chosen warning or danger
 * BLIND_SPOT       large vehicle or cycle stays in the side zone for 1 s    notice
 * LOW_OBSTACLE     cone, pole or kerb stone in the zone                     notice, near warning. Not with the present
 *                                                                           model: it has no such classes
 * MOVED_NEAR       an area with hard borders changes and moves              notice; large and near: 4 s warning, again
 *                                                                           only after 30 s without movement
 * LANE_LEAVING     was 2 s in the middle between two lines, now at a line   warning, once until in the middle again
 *                  recorder: 2 s well inside of one line, now over it       the same; silent with the turn signal
 * TOO_CLOSE        recorder: time gap to the vehicle before the own car,    under 1 s warning without a tone; under 0.5 s
 *                  from its place in metres, up to 10 m, for 1.5 s; not     danger with one tone until it is over
 *                  one that drives away, crosses or is beside
 *                  else: time gap class from the drawn lines for 1.5 s      low notice, very low warning
 * AHEAD_DROVE_OFF  stood 3 s ahead, now clearly smaller, way not taken by   notice for 5 s; never a tone, because it could
 *                  anything else                                            be taken for "go"
 * TIRED_DRIVER     not in this version
 * PICTURE_LOST     camera lost, no pictures, or always the same picture     notice; while driving 6 s warning
 * LENS             dark, covered, dazzled or blurred for 5 s (blurred 20 s) notice
 * </pre>
 *
 * <p>Known limits: a wanted change of the lane warns too when the player does not tell the turn signal, or without the recorder. Hard shadows and
 * light with hard borders can look like movement. A frozen picture that comes through an analogue cable has fresh noise
 * and is not noticed. Dirt on a small part of the lens is not noticed. Time gaps are wrong on hills.
 */
package com.hadesvault.radar.core.feature;
