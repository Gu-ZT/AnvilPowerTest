package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.rpc.IRemoteCallableValidator;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.lang.reflect.Method;

/// 电表读数只能从服务端发送到客户端。
public final class ClientboundRpcValidator implements IRemoteCallableValidator {
    /// 创建客户端方向 RPC 校验器。
    public ClientboundRpcValidator() {
    }

    @Override
    public boolean validate(IPayloadContext context, Method method, Object[] arguments) {
        return context.flow().isClientbound();
    }
}
