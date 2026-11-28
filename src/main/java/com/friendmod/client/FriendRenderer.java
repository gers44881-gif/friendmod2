package com.friendmod.client;

import com.friendmod.FriendEntity;
import com.friendmod.FriendMod;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/**
 * Друг выглядит как игрок. Скин лежит в
 * src/main/resources/assets/friendmod/textures/entity/friend.png
 * — замени этот файл любым скином 64x64, и Друг будет выглядеть по-другому.
 */
public class FriendRenderer extends BipedEntityRenderer<FriendEntity, FriendModel> {
    private static final Identifier TEXTURE = Identifier.of(FriendMod.MOD_ID, "textures/entity/friend.png");

    public FriendRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new FriendModel(ctx.getPart(EntityModelLayers.PLAYER)), 0.5f);
    }

    @Override
    public Identifier getTexture(FriendEntity entity) {
        return TEXTURE;
    }

    @Override
    protected void scale(FriendEntity entity, MatrixStack matrices, float amount) {
        if (entity.isSitting()) {
            matrices.translate(0.0, 0.6, 0.0); // опускаем, чтобы сидел на земле
        }
        matrices.scale(0.9375f, 0.9375f, 0.9375f); // размер как у игрока
    }
}
