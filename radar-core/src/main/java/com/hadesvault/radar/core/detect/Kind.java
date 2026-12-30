/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.Locale;

/**
 * The things this app looks for, by their name in the label file of the model. A plain word stands for a whole group: it is
 * used when the group is sure and the exact kind is not, because a wrong exact name is worse than a plain one. The present
 * model does not know all of them, see MODEL_CARD.md; the others are used as soon as a model has them.
 */
public enum Kind {
    PERSON("person", Group.PERSON, 1f, true),
    BICYCLE("bicycle", Group.CYCLE, 1f, true),
    CAR("car", Group.VEHICLE, 1f, false),
    MOTORCYCLE("motorcycle", Group.CYCLE, 1f, true),
    BUS("bus", Group.VEHICLE, 0.7f, false),
    /** The word for people is "Lorry". */
    TRUCK("truck", Group.VEHICLE, 0.7f, false),
    TRAIN("train", Group.VEHICLE, 0.7f, false),
    VAN("van", Group.VEHICLE, 0.9f, false),
    THREE_WHEELER("three wheeler", Group.VEHICLE, 1f, false),
    /** Plain word. The size of a car, because it can be a small one. */
    VEHICLE("vehicle", Group.VEHICLE, 1f, false),
    /** Also "Vehicle", but it can be a bicycle or a motorcycle, so the careful rules count. No model has it as a class. */
    VEHICLE_OR_CYCLE("vehicle", Group.VEHICLE, 1f, true),
    DOG("dog", Group.ANIMAL, 1.8f, true),
    CAT("cat", Group.ANIMAL, 2.5f, true),
    COW("cow", Group.ANIMAL, 1f, true),
    ELEPHANT("elephant", Group.ANIMAL, 0.6f, true),
    HORSE("horse", Group.ANIMAL, 0.9f, true),
    SHEEP("sheep", Group.ANIMAL, 1.5f, true),
    /** Plain word. Between a dog and a cow. */
    ANIMAL("animal", Group.ANIMAL, 1.3f, true),
    TRAFFIC_LIGHT("traffic light", Group.SIGN, 1f, false),
    STOP_SIGN("stop sign", Group.SIGN, 1f, false),
    /** Plain word. */
    ROAD_SIGN("road sign", Group.SIGN, 1f, false),
    CONE("cone", Group.THING, 1f, false),
    POLE("pole", Group.THING, 1f, false),
    KERB("kerb", Group.THING, 1f, false),
    BARRIER("barrier", Group.THING, 1f, false),
    POTHOLE("pothole", Group.THING, 1f, false),
    SPEED_HUMP("speed hump", Group.THING, 1f, false),
    /** Plain word: something is there, and nobody knows what. */
    OBJECT("object", Group.THING, 1f, false);

    /** Classes that a model easily mixes up. Boxes of one group can be the same object. */
    public enum Group { PERSON, CYCLE, VEHICLE, ANIMAL, SIGN, THING }

    /** As in the label file, with spaces between words. */
    public final String label;
    public final Group group;
    /** Makes box sizes comparable: a cat with a small box is as near as a cow with a big one. */
    public final float sizeFactor;
    /** Has no protection around it. */
    public final boolean vulnerable;
    /** So much surer the detector must be: houses and walls often look like these to it. Measured, see MODEL_CARD.md. */
    public final float doubt;

    Kind(String label, Group group, float sizeFactor, boolean vulnerable) {
        this.label = label;
        this.group = group;
        this.sizeFactor = sizeFactor;
        this.vulnerable = vulnerable;
        doubt = "train".equals(label) ? 0.3f : "object".equals(label) ? 0.1f : 0;
    }

    /** Only a word for its group. */
    public boolean plain() {
        return this == VEHICLE || this == VEHICLE_OR_CYCLE || this == ANIMAL || this == ROAD_SIGN || this == OBJECT;
    }

    /** Persons, animals and all that drives. Signs and standing things have rules of their own. */
    public boolean moves() {
        return group != Group.SIGN && group != Group.THING;
    }

    /** Bicycles, motorcycles and vehicles. */
    public boolean rolls() {
        return group == Group.VEHICLE || group == Group.CYCLE;
    }

    /** The word for all of a group. For a person that is the same one. */
    public static Kind plain(Group g) {
        switch (g) {
            case PERSON: return PERSON;
            case CYCLE: return VEHICLE_OR_CYCLE;
            case VEHICLE: return VEHICLE;
            case ANIMAL: return ANIMAL;
            case SIGN: return ROAD_SIGN;
            default: return OBJECT;
        }
    }

    /** @return null for a class that the app does not use */
    public static Kind byName(String name) {
        String n = name.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        for (Kind k : values()) {
            if (k.label.equals(n)) return k;
        }
        switch (n) {
            case "motorbike": return MOTORCYCLE;
            case "lorry": return TRUCK;
            // Of these only that it is an animal matters, and on a road the model is mostly wrong about which one.
            case "bird": case "bear": case "zebra": case "giraffe": return ANIMAL;
            default: return null;
        }
    }
}
