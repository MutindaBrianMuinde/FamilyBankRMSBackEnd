package co.ke.emtechhousee.emtr.robot;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.LoadState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class BaseLoader {
    public void load() {
        Playwright playwright = Playwright.create();
        Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(false));
        Page page = browser.newPage();
        page.navigate("https://www.moneygram.com/us/en");
        page.waitForLoadState();
        page.navigate("https://www.moneygram.com/us/en/log-in");
        page.waitForLoadState();

//        page.waitForSelector()
        page.fill("input[type='email']", "sgathuh@gmail.com");
        page.waitForLoadState();

//        page.waitForSelector()
        page.fill("input[type='password']", "Visionplus@2031");
        page.waitForLoadState();
        page.press("input[type='password']", "Enter");
        page.waitForLoadState(LoadState.NETWORKIDLE);
        log.warn("login attempt done {}", LoadState.NETWORKIDLE.toString());
        browser.close();
        playwright.close();


    }
}
