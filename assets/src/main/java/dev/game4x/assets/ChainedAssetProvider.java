package dev.game4x.assets;

import java.util.List;
import java.util.Optional;

/** Опрашивает провайдеры по порядку: например, сначала свои ассеты, потом Civ3. */
public final class ChainedAssetProvider implements AssetProvider {

    private final List<AssetProvider> providers;

    public ChainedAssetProvider(List<AssetProvider> providers) {
        this.providers = List.copyOf(providers);
    }

    @Override
    public Optional<RgbaImage> sprite(SpriteKey key) {
        for (AssetProvider provider : providers) {
            Optional<RgbaImage> image = provider.sprite(key);
            if (image.isPresent()) {
                return image;
            }
        }
        return Optional.empty();
    }
}
