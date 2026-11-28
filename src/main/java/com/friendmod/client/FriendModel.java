package com.friendmod.client;

import com.friendmod.FriendEntity;
import com.friendmod.FriendEntity.Emote;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.math.MathHelper;

/**
 * Модель как у игрока + анимации эмоций.
 * Углы в радианах: 3.14 = пол-оборота.
 * pitch — наклон вперёд/назад, yaw — поворот влево/вправо, roll — наклон вбок.
 */
public class FriendModel extends PlayerEntityModel<FriendEntity> {

    public FriendModel(ModelPart root) {
        super(root, false);
    }

    @Override
    public void setAngles(FriendEntity entity, float limbAngle, float limbDistance, float t, float headYaw, float headPitch) {
        super.setAngles(entity, limbAngle, limbDistance, t, headYaw, headPitch);

        switch (entity.getEmote()) {
            case Emote.WAVE -> { // машет правой рукой
                rightArm.pitch = -2.8f;
                rightArm.yaw = 0f;
                rightArm.roll = 0.3f + MathHelper.sin(t * 0.6f) * 0.45f;
            }
            case Emote.CHEER -> { // обе руки вверх, радуется
                rightArm.pitch = -2.9f + MathHelper.sin(t * 0.8f) * 0.15f;
                leftArm.pitch = -2.9f - MathHelper.sin(t * 0.8f) * 0.15f;
                rightArm.roll = 0.35f;
                leftArm.roll = -0.35f;
                rightArm.yaw = 0f;
                leftArm.yaw = 0f;
            }
            case Emote.DANCE -> { // танец
                float s = MathHelper.sin(t * 0.45f);
                rightArm.pitch = -1.6f + s * 1.1f;
                leftArm.pitch = -1.6f - s * 1.1f;
                rightArm.roll = 0.4f;
                leftArm.roll = -0.4f;
                head.roll = s * 0.25f;
                head.pitch = MathHelper.cos(t * 0.9f) * 0.15f;
                rightLeg.roll = Math.max(0f, s) * 0.3f;
                leftLeg.roll = Math.min(0f, s) * 0.3f;
            }
            case Emote.SIT -> sitPose();
            case Emote.SLEEP -> {
                sitPose();
                head.pitch = 0.7f + MathHelper.sin(t * 0.05f) * 0.05f;
                head.yaw = 0f;
                rightArm.pitch = -0.2f;
                leftArm.pitch = -0.2f;
            }
            case Emote.NOD -> head.pitch = 0.15f + MathHelper.sin(t * 0.7f) * 0.35f; // кивает "да"
            case Emote.SHAKE -> head.yaw = MathHelper.sin(t * 0.7f) * 0.55f;          // мотает "нет"
            case Emote.THINK -> { // рука у подбородка
                rightArm.pitch = -2.0f;
                rightArm.yaw = -0.7f;
                rightArm.roll = 0f;
                head.pitch = -0.15f;
                head.roll = 0.15f + MathHelper.sin(t * 0.1f) * 0.05f;
            }
            case Emote.SAD -> { // грустит
                head.pitch = 0.65f;
                head.yaw *= 0.3f;
                rightArm.pitch = 0.15f;
                leftArm.pitch = 0.15f;
                rightArm.roll = -0.05f;
                leftArm.roll = 0.05f;
            }
            case Emote.TALK -> { // разговаривает: чуть кивает и жестикулирует
                head.pitch += MathHelper.sin(t * 1.3f) * 0.07f;
                rightArm.pitch += -0.35f + MathHelper.sin(t * 0.9f) * 0.25f;
            }
            default -> { }
        }

        // Внешний слой скина (шапка, рукава) повторяет основной
        hat.copyTransform(head);
        jacket.copyTransform(body);
        rightSleeve.copyTransform(rightArm);
        leftSleeve.copyTransform(leftArm);
        rightPants.copyTransform(rightLeg);
        leftPants.copyTransform(leftLeg);
    }

    private void sitPose() {
        rightLeg.pitch = -1.41f;
        leftLeg.pitch = -1.41f;
        rightLeg.yaw = 0.31f;
        leftLeg.yaw = -0.31f;
        rightLeg.roll = 0f;
        leftLeg.roll = 0f;
        rightArm.pitch = -0.6f;
        leftArm.pitch = -0.6f;
    }
}
