package m.co.rh.id.a_news_provider.app.provider.command;

import android.content.Context;

import java.util.concurrent.ExecutorService;

import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.subjects.BehaviorSubject;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.service.RssService;
import m.co.rh.id.a_news_provider.base.provider.component.dao.RssDao;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.aprovider.Provider;

public class EditRssLinkCmd {
    private final Context mAppContext;
    private final ExecutorService mExecutorService;
    private final RssDao mRssDao;
    private final RssChangeNotifier mRssChangeNotifier;
    private final RssService mRssService;
    private final BehaviorSubject<String> mUrlValidationBehaviorSubject;

    public EditRssLinkCmd(Provider provider) {
        mAppContext = provider.getContext().getApplicationContext();
        mExecutorService = provider.get(ExecutorService.class);
        mRssDao = provider.get(RssDao.class);
        mRssChangeNotifier = provider.get(RssChangeNotifier.class);
        mRssService = provider.get(RssService.class);
        mUrlValidationBehaviorSubject = BehaviorSubject.create();
    }

    public boolean validUrl(String url) {
        RssService.UrlError urlError = mRssService.checkUrl(url);
        if (urlError == null) {
            mUrlValidationBehaviorSubject.onNext("");
            return true;
        }
        mUrlValidationBehaviorSubject.onNext(mAppContext.getString(urlError.messageId));
        return false;
    }

    public Single<String> execute(long rssItemId, final String url) {
        return Single.fromCallable(() -> {
                    // deliberately NOT RssService.buildRequestUrl: prepend-only, no normalization (per commit 9accb4a)
                    final StringBuilder requestUrl = new StringBuilder(url);
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        requestUrl.insert(0, "https://");
                    }
                    if (validUrl(requestUrl.toString())) {
                        RssItem rssItem = mRssDao.findRssItemById(rssItemId);
                        rssItem.link = requestUrl.toString();
                        mRssDao.updateRssItem(rssItem);
                        mRssChangeNotifier.updatedRssItem(rssItem);
                        return requestUrl.toString();
                    } else {
                        throw new RuntimeException(getValidationError());
                    }
                })
                .subscribeOn(Schedulers.from(mExecutorService));
    }

    // validation message
    public Flowable<String> getUrlValidation() {
        return Flowable.fromObservable(mUrlValidationBehaviorSubject, BackpressureStrategy.BUFFER);
    }

    public String getValidationError() {
        String validation = mUrlValidationBehaviorSubject.getValue();
        if (validation == null) {
            validation = "";
        }
        return validation;
    }
}
