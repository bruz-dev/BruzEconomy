package dev.bruz.economy.mixin;

import dev.bruz.economy.BruzEconomy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Also covers relocation paths writing directly to LevelChunk, including Sable 2.0.6 moveBlocks. */
@Mixin(LevelChunk.class)
abstract class AnchorMixin {
    @Inject(method="setBlockState",at=@At("HEAD"),cancellable=true)
    private void bruzeconomy$guard(BlockPos pos,BlockState next,boolean moving,CallbackInfoReturnable<BlockState> result){
        if(!BruzEconomy.guardCandidate(pos,next))return;
        var chunk=(LevelChunk)(Object)this;
        if(chunk.getLevel() instanceof ServerLevel level &&
                BruzEconomy.preventWrite(level,pos,chunk.getBlockState(pos),next))
            result.setReturnValue(null);
    }
}
