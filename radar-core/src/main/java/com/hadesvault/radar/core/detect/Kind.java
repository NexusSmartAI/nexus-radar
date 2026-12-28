/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/** The things this app looks for, by their name in the COCO data set. */
public enum Kind {
    PERSON("person", Group.PERSON, 1f, true),
    BICYCLE("bicycle", Group.CYCLE, 1f, true),
    CAR("car", Group.VEHICLE, 1f, false),
    MOTORCYCLE("motorcycle", Group.CYCLE, 1f, true),
    BUS("bus", Group.VEHICLE, 0.7f, false),
    TRUCK("truck", Group.VEHICLE, 0.7f, false),
    TRAIN("train", Group.VEHICLE, 0.7f, false),
    DOG("dog", Group.ANIMAL, 1.8f, true),
    CAT("cat", Group.ANIMAL, 2.5f, true),
    COW("cow", Group.ANIMAL, 1f, true),
    ELEPHANT("elephant", Group.ANIMAL, 0.6f, true),
    HORSE("horse", Group.ANIMAL, 0.9f, true),
    SHEEP("sheep", Group.ANIMAL, 1.5f, true);

    /** Classes that a model easily mixes up. Boxes of one group can be the same object. */
    public enum Group { PERSON, CYCLE, VEHICLE, ANIMAL }

    public final String coco;
    public final Group group;
    /** Makes box sizes comparable: a cat with a small box is as near as a cow with a big one. */
    public final float sizeFactor;
    /** Has no protection around it. */
    public final boolean vulnerable;

    Kind(String coco, Group group, float sizeFactor, boolean vulnerable) {
        this.coco = coco;
        this.group = group;
        this.sizeFactor = sizeFactor;
        this.vulnerable = vulnerable;
    }

    /** @return null for a class that the app does not use */
    public static Kind byName(String name) {
        for (Kind k : values()) {
            if (k.coco.equals(name)) return k;
        }
        return "motorbike".equals(name) ? MOTORCYCLE : null;
    }
}
