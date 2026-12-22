package m.co.rh.id.a_news_provider.app.provider;

import m.co.rh.id.a_news_provider.app.provider.command.DeleteRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.EditRssLinkCmd;
import m.co.rh.id.a_news_provider.app.provider.command.FetchArticleContentCmd;
import m.co.rh.id.a_news_provider.app.provider.command.FeedHealthCmd;
import m.co.rh.id.a_news_provider.app.provider.command.MarkAllReadCmd;
import m.co.rh.id.a_news_provider.app.provider.command.MarkItemsReadOnScrollCmd;
import m.co.rh.id.a_news_provider.app.provider.command.NewRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.OpmlCmd;
import m.co.rh.id.a_news_provider.app.provider.command.PagedRssItemsCmd;
import m.co.rh.id.a_news_provider.app.provider.command.PauseRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.RenameRssFeedCmd;
import m.co.rh.id.a_news_provider.app.provider.command.RssQueryCmd;
import m.co.rh.id.a_news_provider.app.provider.command.SearchRssItemsCmd;
import m.co.rh.id.a_news_provider.app.provider.command.SyncChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.SyncRssCmd;
import m.co.rh.id.a_news_provider.app.provider.command.ToggleNotifyRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.TranslateArticleCmd;
import m.co.rh.id.a_news_provider.app.provider.command.UpdateRssItemIsFavoriteCmd;
import m.co.rh.id.a_news_provider.app.provider.command.UpdateRssItemIsReadCmd;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

public class CommandProviderModule implements ProviderModule {

    @Override
    public void provides(ProviderRegistry providerRegistry, Provider provider) {
        providerRegistry.registerLazy(PagedRssItemsCmd.class, () -> new PagedRssItemsCmd(provider));
        providerRegistry.registerLazy(PauseRssChannelCmd.class, () -> new PauseRssChannelCmd(provider));
        providerRegistry.registerLazy(ToggleNotifyRssChannelCmd.class, () -> new ToggleNotifyRssChannelCmd(provider));
        providerRegistry.registerLazy(NewRssChannelCmd.class, () -> new NewRssChannelCmd(provider));
        providerRegistry.registerLazy(RenameRssFeedCmd.class, () -> new RenameRssFeedCmd(provider));
        providerRegistry.registerLazy(SyncRssCmd.class, () -> new SyncRssCmd(provider));
        providerRegistry.registerLazy(SyncChannelCmd.class, () -> new SyncChannelCmd(provider));
        providerRegistry.registerLazy(FeedHealthCmd.class, () -> new FeedHealthCmd(provider));
        providerRegistry.registerLazy(RssQueryCmd.class, () -> new RssQueryCmd(provider));
        providerRegistry.registerLazy(EditRssLinkCmd.class, () -> new EditRssLinkCmd(provider));
        providerRegistry.registerLazy(UpdateRssItemIsReadCmd.class, () -> new UpdateRssItemIsReadCmd(provider));
        providerRegistry.registerLazy(UpdateRssItemIsFavoriteCmd.class, () -> new UpdateRssItemIsFavoriteCmd(provider));
        providerRegistry.registerLazy(DeleteRssChannelCmd.class, () -> new DeleteRssChannelCmd(provider));
        providerRegistry.registerLazy(OpmlCmd.class, () -> new OpmlCmd(provider));
        providerRegistry.registerLazy(MarkAllReadCmd.class, () -> new MarkAllReadCmd(provider));
        providerRegistry.registerLazy(SearchRssItemsCmd.class, () -> new SearchRssItemsCmd(provider));
        providerRegistry.registerLazy(MarkItemsReadOnScrollCmd.class, () -> new MarkItemsReadOnScrollCmd(provider));
        providerRegistry.registerLazy(FetchArticleContentCmd.class, () -> new FetchArticleContentCmd(provider));
        providerRegistry.registerLazy(TranslateArticleCmd.class, () -> new TranslateArticleCmd(provider));
    }
}
