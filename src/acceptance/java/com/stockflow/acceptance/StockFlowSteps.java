package com.stockflow.acceptance;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.Scenario;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.openqa.selenium.By;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeDriverService;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedCondition;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.time.Duration;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.zip.ZipFile;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class StockFlowSteps {
    private static final By FORM_SAVE = By.cssSelector("main form button.btn-primary");
    private static final By TOP_BAR_TITLE = By.cssSelector(".app-topbar h1");
    private static final By TABLE_SEARCH = By.cssSelector("main .dt-search input");
    private static final By CATALOGUE_ROWS = By.cssSelector("#articles-table tbody");

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final String code = "AT-" + suffix;
    private final String supplier = "Fournisseur test " + suffix;
    private String designation = "Article test " + suffix;
    private URI origin;
    private ChromeDriver browser;
    private WebDriverWait wait;
    private String articlePath;
    private String requestPath;
    private final String testPassword = UUID.randomUUID().toString();
    private String orderPath;
    private byte[] articleImage;
    private String entryReason;
    private String exitReason;

    @Before
    public void openBrowser() {
        origin = URI.create(requiredEnv("STOCKFLOW_ACCEPTANCE_BASE_URL"));
        if (!"http".equals(origin.getScheme()) || !("127.0.0.1".equals(origin.getHost()) || "localhost".equals(origin.getHost()))
                || origin.getPort() <= 0 || origin.getPort() == 8080
                || origin.getUserInfo() != null || origin.getQuery() != null || origin.getFragment() != null
                || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))) {
            throw new IllegalArgumentException("STOCKFLOW_ACCEPTANCE_BASE_URL must be the origin of a dedicated local test app on a port other than 8080.");
        }

        var options = new ChromeOptions().addArguments("--headless=new", "--window-size=1440,1000");
        var binary = System.getenv("STOCKFLOW_ACCEPTANCE_CHROME_BINARY");
        if (binary != null && !binary.isBlank()) options.setBinary(binary);

        var driverPath = System.getenv("STOCKFLOW_ACCEPTANCE_CHROMEDRIVER");
        if (driverPath == null || driverPath.isBlank()) {
            browser = new ChromeDriver(options);
        } else {
            var service = new ChromeDriverService.Builder().usingDriverExecutable(new File(driverPath)).build();
            browser = new ChromeDriver(service, options);
        }
        browser.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(20));
        wait = new WebDriverWait(browser, Duration.ofSeconds(15));
    }

    @After
    public void closeBrowser(Scenario scenario) {
        if (browser == null) return;
        try {
            if (scenario.isFailed()) {
                scenario.attach(browser.getScreenshotAs(OutputType.BYTES), "image/png", "Browser at failure");
            }
        } finally {
            browser.quit();
        }
    }

    @Given("I open the protected catalogue without a session")
    public void requireLogin() {
        open("/articles");
        waitForPath("/login");
        assertTrue(visible(By.id("email")).isDisplayed());
    }

    @When("I attempt to sign in with an incorrect password")
    public void rejectCredentials() {
        login(requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL"), UUID.randomUUID().toString());
    }

    @Then("the login form reports invalid credentials")
    public void invalidCredentials() {
        waitForPath("/login");
        assertTrue(visible(By.cssSelector(".alert-danger")).getText().contains("incorrect"));
    }

    @Given("I sign in as the administrator")
    public void signInAdmin() {
        login(requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL"), requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD"));
        dashboard();
    }

    @Given("I sign in as the demo employee")
    public void signInEmployee() {
        login("employe@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        dashboard();
    }

    @Then("the StockFlow dashboard is shown")
    public void dashboard() {
        waitForPath("/");
        assertEquals("Tableau de bord", visible(TOP_BAR_TITLE).getText());
    }

    @When("I try to open the stock entry form")
    public void openStockEntry() {
        open("/stock/movements/new?type=entry");
    }

    @Then("access to the stock entry form is denied")
    public void stockEntryDenied() {
        assertForbidden(browser.getCurrentUrl());
        assertTrue(browser.findElements(By.name("articleId")).isEmpty());
    }

    @Given("I create a supplier and an article in the catalogue")
    public void createCatalogueFixtures() {
        open("/suppliers/new");
        fill("name", supplier);
        click(FORM_SAVE);
        waitForPath("/suppliers");

        open("/articles/new");
        fill("code", code);
        fill("designation", designation);
        fill("unit", "unit");
        select("categoryId").getOptions().stream()
                .filter(option -> !option.getAttribute("value").isBlank())
                .findFirst().orElseThrow(() -> new AssertionError("The demo category was not seeded")).click();
        select("supplierId").selectByVisibleText(supplier);
        click(FORM_SAVE);
        articlePath = wait.until(driver -> path().matches("/articles/[0-9]+") ? path() : null);
        assertEquals(designation, visible(TOP_BAR_TITLE).getText());
    }

    @When("I search for the article by its code")
    public void searchCatalogue() {
        open("/articles");
        var search = visible(TABLE_SEARCH);
        search.sendKeys(code);
    }

    @Then("the article appears in the catalogue")
    public void articleFound() {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(CATALOGUE_ROWS, code));
        assertTrue(visible(CATALOGUE_ROWS).getText().contains(designation));
    }

    @When("I change the article designation")
    public void changeDesignation() {
        open(articlePath + "/edit");
        designation = "Article modifie " + suffix;
        fill("designation", designation);
        click(FORM_SAVE);
        waitForPath(articlePath);
    }

    @Then("the new designation persists")
    public void designationPersists() {
        open(articlePath);
        assertEquals(designation, visible(TOP_BAR_TITLE).getText());
    }

    @When("I archive the article")
    public void archive() {
        open(articlePath);
        click(By.cssSelector("main form[data-confirm-delete] button"));
        confirmDialog();
        wait.until(driver -> path().equals("/articles"));
    }

    @Then("the catalogue search no longer finds it")
    public void articleArchived() {
        searchCatalogue();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(CATALOGUE_ROWS, "Aucun résultat"));
        assertFalse(visible(CATALOGUE_ROWS).getText().contains(code));
    }

    @When("I record an entry of {int} units")
    public void recordEntry(int quantity) {
        entryReason = code + "-entry-" + quantity;
        submitMovement("entry", quantity, entryReason);
        waitForPath("/stock/movements");
    }

    @When("I record an exit of {int} units")
    public void recordExit(int quantity) {
        exitReason = code + "-exit-" + quantity;
        submitMovement("exit", quantity, exitReason);
        waitForPath("/stock/movements");
    }

    @When("I attempt an exit of {int} units")
    public void overdraw(int quantity) {
        submitMovement("exit", quantity, code + "-rejected");
    }

    @Then("the exit is rejected for insufficient stock")
    public void rejectOverdraw() {
        assertFormError("Stock insuffisant");
    }

    @Then("the available stock is {int} units")
    public void checkStock(int quantity) {
        open(articlePath);
        assertEquals(quantity + " unit", detail("Stock disponible"));
    }

    @Then("the movement history shows the entry and the accepted exit")
    public void checkHistory() {
        open("/stock/movements?articleId=" + articleId());
        String rows = visible(By.cssSelector("main tbody")).getText();
        assertTrue(rows.contains(entryReason) && rows.contains(exitReason));
        assertFalse(rows.contains(code + "-rejected"));
    }

    @When("I create a supplier order for {int} units")
    public void createOrder(int quantity) {
        open("/orders/new");
        select("supplierId").selectByVisibleText(supplier);
        select("items[0].articleId").selectByValue(articleId());
        fill("items[0].quantity", Integer.toString(quantity));
        click(FORM_SAVE);
        orderPath = wait.until(driver -> path().matches("/orders/[0-9]+") ? path() : null);
        assertTrue(visible(By.cssSelector("main tbody")).getText().contains(code));
    }

    @Then("the order status is {string}")
    public void checkOrderStatus(String status) {
        open(orderPath);
        assertEquals(status, detail("Statut"));
    }

    @When("I mark the order as ordered")
    public void ordered() {
        transition("ordered");
    }

    @When("I mark the order as received")
    public void received() {
        transition("received");
    }


    @When("I create a catalogue-only role and user through administration")
    public void createRestrictedUser() {
        click(By.cssSelector(".app-sidebar a[href='/admin/roles']"));
        click(By.cssSelector("main a[href='/admin/roles/new']"));
        fill("name", "catalogue-" + suffix);
        select("permissions").selectByValue("articles.view");
        click(FORM_SAVE);
        waitForPath("/admin/roles");

        click(By.cssSelector(".app-sidebar a[href='/admin/users']"));
        click(By.cssSelector("main a[href='/admin/users/new']"));
        fill("name", "Acceptance user " + suffix);
        fill("email", testEmail());
        fill("password", testPassword);
        select("roleIds").selectByVisibleText("catalogue-" + suffix);
        click(FORM_SAVE);
        waitForPath("/admin/users");
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector("main tbody"), testEmail()));
    }

    @Then("the new user can browse articles but cannot manage users or roles")
    public void verifyRestrictedUser() {
        switchAccount(testEmail(), testPassword);
        click(By.cssSelector(".app-sidebar a[href='/articles']"));
        waitForPath("/articles");
        assertEquals("Articles", visible(TOP_BAR_TITLE).getText());
        assertTrue(browser.findElements(By.cssSelector(".app-sidebar a[href='/admin/users'], .app-sidebar a[href='/admin/roles']")).isEmpty());
        for (String path : new String[] {"/admin/users", "/admin/roles"}) {
            open(path);
            assertForbidden(browser.getCurrentUrl());
        }
    }

    @When("I attempt to create a user with a short password")
    public void invalidNewUser() {
        open("/admin/users/new");
        fill("name", "Invalid user " + suffix);
        fill("email", testEmail());
        fill("password", "short");
        select("roleIds").selectByVisibleText("employe");
        click(FORM_SAVE);
    }

    @Then("the form displays the password error and the user is absent")
    public void verifyInvalidUser() {
        assertFormError("12");
        open("/admin/users?search=" + testEmail());
        assertFalse(visible(By.cssSelector("main")).getText().contains(testEmail()));
    }

    @When("I edit the supplier and attempt to delete it")
    public void editLinkedSupplier() {
        open("/suppliers?search=" + URLEncoder.encode(supplier, StandardCharsets.UTF_8));
        click(By.cssSelector("main tbody a[href$='/edit']"));
        String supplierEdit = path();
        fill("contact", "Acceptance contact " + suffix);
        click(FORM_SAVE);
        waitForPath("/suppliers");
        open(supplierEdit);
        assertEquals("Acceptance contact " + suffix, visible(By.name("contact")).getDomProperty("value"));
        click(By.cssSelector("main form[data-confirm-delete] button"));
        confirmDialog();
    }

    @Then("StockFlow keeps the supplier linked to its article")
    public void linkedSupplierStays() {
        assertFormError("Ce fournisseur est associé");
        open(articlePath);
        assertEquals(supplier, detail("Fournisseur"));
    }

    @When("the employee requests {int} units of the article")
    public void submitInternalRequest(int quantity) {
        switchAccount("employe@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        click(By.cssSelector(".app-sidebar a[href='/requests?queue=own']"));
        click(By.cssSelector("main a[href='/requests/new']"));
        select("items[0].articleId").selectByValue(articleId());
        fill("items[0].quantity", Integer.toString(quantity));
        click(FORM_SAVE);
        requestPath = wait.until(driver -> path().matches("/requests/[0-9]+") ? path() : null);
        assertEquals("En attente du chef", detail("Statut"));
        assertEquals("cancel", select("decision").getOptions().getLast().getDomProperty("value"));
    }

    @When("the department head approves it and the stock manager releases it")
    public void approveInternalRequest() {
        switchAccount("chef@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        decide("approve_chef", "En attente du stock");
        switchAccount("stock@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        decide("approve_stock", "Terminée");
    }

    @Then("the requester sees the completed request and its delivery document link")
    public void completedRequest() {
        switchAccount("employe@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        assertEquals("Terminée", detail("Statut"));
        assertTrue(visible(By.cssSelector("main a[href^='/documents/delivery/']")).isDisplayed());
    }

    @Then("the dashboard links to the low-stock article and the alert can be marked read")
    public void lowStockDashboardAndNotification() {
        open("/");
        assertTrue(visible(By.id("movementsChart")).isDisplayed());
        click(By.cssSelector("main a[href='/articles?low_stock=1']"));
        waitForPath("/articles");
        assertTrue(visible(By.id("filter-low-stock")).isSelected());
        visible(TABLE_SEARCH).sendKeys(code);
        articleFound();

        click(By.cssSelector(".app-topbar a[href='/notifications']"));
        By notice = By.xpath("//main//a[contains(normalize-space(), '" + designation + "') and starts-with(normalize-space(), 'Stock faible')]/ancestor::div[contains(@class, 'list-group-item')][1]");
        WebElement row = visible(notice);
        row.findElement(By.cssSelector("form button")).click();
        ExpectedCondition<Boolean> markedRead = ExpectedConditions.refreshed(driver -> {
            var notices = driver.findElements(notice);
            return !notices.isEmpty() && notices.getFirst().findElements(By.cssSelector("form button")).isEmpty();
        });
        wait.until(markedRead);
        browser.navigate().refresh();
        wait.until(markedRead);
    }

    @Then("the audit records the stock change")
    public void stockAudit() {
        click(By.cssSelector(".app-sidebar a[href='/admin/audit']"));
        open("/admin/audit?subject=stock");
        By row = By.xpath("//main//tr[td[normalize-space()='Sortie'] and td[normalize-space()='stock #" + articleId() + "']]");
        assertTrue(visible(row).getText().contains(exitReason));
    }

    @When("I import a CSV with one valid row and one invalid row")
    public void importCatalogue() throws IOException {
        open("/articles");
        click(By.cssSelector("main a[href='/articles/import']"));
        Path upload = Files.createTempFile("stockflow-kan14-", ".csv");
        try {
            Files.writeString(upload, "code;designation;categorie\n" + code + ";" + designation + ";Petites fournitures (démo)\n"
                    + "AT-BAD-" + suffix + ";;Petites fournitures (démo)\n");
            browser.findElement(By.id("file")).sendKeys(upload.toAbsolutePath().toString());
            click(FORM_SAVE);
            By result = By.cssSelector("main [aria-live='polite']");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(result, "1 créé(s), 0 mis à jour"));
            assertTrue(visible(result).getText().contains("Ligne 3"));
        } finally {
            Files.deleteIfExists(upload);
        }
    }

    @Then("the filtered catalogue exports that article in CSV, Excel and PDF")
    public void exportsMatchSearch() throws IOException {
        searchCatalogue();
        articleFound();
        assertTrue(new String(export("csv"), StandardCharsets.UTF_8).contains(code));
        Path file = Files.createTempFile("stockflow-kan14-", ".xlsx");
        try {
            Files.write(file, export("xlsx"));
            try (var workbook = new ZipFile(file.toFile())) {
                assertTrue(workbookText(workbook, "xl/workbook.xml").contains("StockFlow"));
                assertTrue(workbookText(workbook, "xl/worksheets/sheet1.xml").contains(code));
            }
        } finally {
            Files.deleteIfExists(file);
        }
        assertTrue(new String(export("pdf"), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }


    @When("I import an XLSX workbook with a new article, an update and an invalid row")
    public void importWorkbook() throws IOException {
        open("/articles");
        click(By.cssSelector("main a[href='/articles/import']"));
        Path upload = Files.createTempFile("stockflow-kan14-", ".xlsx");
        try {
            Files.write(upload, CatalogueWorkbook.fixture(code, suffix));
            browser.findElement(By.id("file")).sendKeys(upload.toAbsolutePath().toString());
            click(FORM_SAVE);
            By result = By.cssSelector("main [aria-live='polite']");
            wait.until(ExpectedConditions.textToBePresentInElementLocated(result, "1 créé(s), 1 mis à jour"));
            assertTrue(visible(result).getText().contains("Ligne 4"));
        } finally {
            Files.deleteIfExists(upload);
        }
    }

    @Then("the workbook changes only the valid articles and leaves existing stock at {int} units")
    public void verifyWorkbook(int quantity) {
        checkStock(quantity);
        assertEquals("XLSX updated " + suffix, visible(TOP_BAR_TITLE).getText());
        open("/articles");
        visible(TABLE_SEARCH).sendKeys("XLSX-NEW-" + suffix);
        wait.until(ExpectedConditions.textToBePresentInElementLocated(CATALOGUE_ROWS, "XLSX new " + suffix));
        open("/articles");
        visible(TABLE_SEARCH).sendKeys("XLSX-BAD-" + suffix);
        wait.until(ExpectedConditions.textToBePresentInElementLocated(CATALOGUE_ROWS, "Aucun résultat"));
    }

    @When("I upload a valid article image")
    public void uploadImage() throws IOException {
        var bitmap = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        bitmap.setRGB(0, 0, 0x336699);
        var output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(bitmap, "png", output));
        articleImage = output.toByteArray();
        open(articlePath);
        uploadArticleFile(articleImage, () -> {
            wait.until(driver -> Boolean.TRUE.equals(browser.executeScript("""
                    const image = document.querySelector('main img.img-thumbnail');
                    return image?.complete && image.naturalWidth === 3 && image.naturalHeight === 2;
                    """)));
        });
    }

    @Then("the article displays the uploaded image")
    public void verifyUploadedImage() {
        browser.navigate().refresh();
        var image = visible(By.cssSelector("main img.img-thumbnail"));
        assertArrayEquals(articleImage, fetchBytes(image.getDomProperty("src")));
    }

    @When("I upload invalid image content")
    public void uploadInvalidImage() throws IOException {
        uploadArticleFile("Not an image".getBytes(StandardCharsets.UTF_8), () -> wait.until(
                ExpectedConditions.textToBePresentInElementLocated(By.cssSelector("main [data-upload-error]"),
                        "Formats d'image acceptés")));
    }

    @Then("the upload is rejected and the original image is unchanged")
    public void imageUnchanged() {
        verifyUploadedImage();
    }

    @When("the stock manager marks all notifications read")
    public void markAllNotifications() {
        switchAccount("stock@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        click(By.cssSelector(".app-topbar a[href='/notifications']"));
        assertEquals(2, browser.findElements(unreadArticleAlerts()).size());
        click(By.cssSelector("main form[action='/notifications/read-all'] button"));
        wait.until(ExpectedConditions.invisibilityOfElementLocated(By.cssSelector(".app-topbar a[href='/notifications'] .badge")));
    }

    @Then("the manager's unread alerts are cleared and the administrator's alerts remain unread")
    public void verifyBulkRead() {
        browser.navigate().refresh();
        assertTrue(browser.findElements(unreadArticleAlerts()).isEmpty());
        assertTrue(browser.findElements(By.cssSelector(".app-topbar a[href='/notifications'] .badge")).isEmpty());
        switchAccount(requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL"), requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD"));
        click(By.cssSelector(".app-topbar a[href='/notifications']"));
        assertEquals(2, browser.findElements(unreadArticleAlerts()).size());
    }

    @When("the request is cancelled by the requester")
    public void cancelInternalRequest() {
        decide("cancel", "Annulée");
    }

    @When("the request is rejected by the department head")
    public void rejectByDepartmentHead() {
        switchAccount("chef@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        rejectRequest("reject_chef", "En attente du chef", "Rejetée par le chef");
    }

    @When("the request is rejected by the stock manager")
    public void rejectByStockManager() {
        switchAccount("chef@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        decide("approve_chef", "En attente du stock");
        switchAccount("stock@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        rejectRequest("reject_stock", "En attente du stock", "Rejetée par le stock");
    }

    @Then("the requester sees the terminal status {string} without a delivery document")
    public void verifyClosedRequest(String status) {
        switchAccount("employe@example.invalid", requiredEnv("STOCKFLOW_DEMO_PASSWORD"));
        open(requestPath);
        assertEquals(status, detail("Statut"));
        assertTrue(browser.findElements(By.cssSelector("main #decision, main a[href^='/documents/delivery/']")).isEmpty());
    }

    @When("I cancel the order from {string}")
    public void cancelOrder(String status) {
        if (status.equals("Commandée")) {
            transition("ordered");
        } else {
            assertRejectedOrderTransition("received");
        }
        checkOrderStatus(status);
        transition("cancelled");
        checkOrderStatus("Annulée");
    }

    @Then("the order cannot be received after cancellation")
    public void verifyCancelledOrder() {
        assertTrue(browser.findElements(By.cssSelector("main button[name='status']")).isEmpty());
        assertRejectedOrderTransition("received");
        checkOrderStatus("Annulée");
    }

    @Then("the stock is still {int} units with only the original entry in history")
    public void verifyNoStockMovement(int quantity) {
        switchAccount(requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL"), requiredEnv("STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD"));
        checkStock(quantity);
        open("/stock/movements?articleId=" + articleId());
        var rows = visible(By.cssSelector("main tbody")).findElements(By.cssSelector("tr"));
        assertEquals(1, rows.size());
        assertTrue(rows.getFirst().getText().contains(entryReason));
    }

    private void rejectRequest(String decision, String originalStatus, String rejectedStatus) {
        select("decision").selectByValue(decision);
        click(FORM_SAVE);
        assertFormError("Le commentaire est obligatoire en cas de rejet");
        open(requestPath);
        assertEquals(originalStatus, detail("Statut"));
        fill("comment", "Rejet de test " + suffix);
        decide(decision, rejectedStatus);
    }

    private void assertRejectedOrderTransition(String status) {
        var response = browser.executeAsyncScript("""
                const done = arguments[arguments.length - 1];
                const [path, status] = arguments;
                fetch('/api/csrf').then(response => response.json()).then(csrf => fetch(path, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
                    body: JSON.stringify({status})
                })).then(response => done([response.status, response.headers.get('content-type')]))
                   .catch(error => done([0, error.message]));
                """, "/api" + orderPath + "/status", status);
        var details = (java.util.List<?>) response;
        assertEquals(409, ((Number) details.getFirst()).intValue(), details.toString());
        assertTrue(details.get(1).toString().startsWith("application/problem+json"));
    }

    private By unreadArticleAlerts() {
        return By.xpath("//main//div[contains(@class,'list-group-item')][.//a[starts-with(normalize-space(),'Stock faible') and contains(normalize-space(),'"
                + designation + "')]]//form/button");
    }

    private void uploadArticleFile(byte[] bytes, Runnable verify) throws IOException {
        Path upload = Files.createTempFile("stockflow-kan14-", ".png");
        try {
            Files.write(upload, bytes);
            browser.findElement(By.id("image")).sendKeys(upload.toAbsolutePath().toString());
            click(By.cssSelector("main form[data-multipart] button"));
            verify.run();
        } finally {
            Files.deleteIfExists(upload);
        }
    }

    private String workbookText(ZipFile workbook, String path) throws IOException {
        var entry = workbook.getEntry(path);
        assertNotNull(entry, "Missing workbook entry " + path);
        try (var data = workbook.getInputStream(entry)) {
            return new String(data.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private byte[] export(String format) {
        var link = visible(By.cssSelector("main a[href*='/exports/articles." + format + "']"));
        String href = wait.until(driver -> {
            String target = link.getDomProperty("href");
            String query = URI.create(target).getQuery();
            return query != null && query.contains("search=" + code) ? target : null;
        });
        return fetchBytes(href);
    }

    private byte[] fetchBytes(String href) {
        String encoded = (String) browser.executeAsyncScript("""
                const finish = arguments[arguments.length - 1];
                fetch(arguments[0]).then(response => {
                    if (!response.ok) throw Error(response.status);
                    return response.blob();
                }).then(blob => {
                    const file = new FileReader();
                    file.onloadend = () => finish(file.result.split(',')[1]);
                    file.readAsDataURL(blob);
                }).catch(error => finish('Download error ' + error.message));
                """, href);
        assertFalse(encoded.startsWith("Download error"), encoded);
        return Base64.getDecoder().decode(encoded);
    }

    private void assertForbidden(String url) {
        var status = (Number) browser.executeAsyncScript("""
                const finish = arguments[arguments.length - 1];
                fetch(arguments[0]).then(response => finish(response.status)).catch(() => finish(0));
                """, url);
        assertEquals(403, status.intValue());
    }

    private void confirmDialog() {
        click(By.cssSelector("dialog[open] [data-confirm-action-submit]"));
    }

    private void assertFormError(String message) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.cssSelector("main .alert-danger"), message));
    }

    private void decide(String decision, String expectedStatus) {
        select("decision").selectByValue(decision);
        click(FORM_SAVE);
        if (decision.equals("cancel")) confirmDialog();
        wait.until(ExpectedConditions.textToBePresentInElementLocated(detailLocator("Statut"), expectedStatus));
    }

    private void switchAccount(String email, String password) {
        browser.manage().deleteAllCookies();
        login(email, password);
        dashboard();
    }

    private String testEmail() {
        return "kan14-" + suffix + "@example.invalid";
    }

    private void login(String email, String password) {
        open("/login");
        fill("email", email);
        fill("password", password);
        click(By.cssSelector("form[action='/login'] button"));
    }

    private void submitMovement(String type, int quantity, String reason) {
        open("/stock/movements/new?type=" + type);
        select("articleId").selectByValue(articleId());
        fill("quantity", Integer.toString(quantity));
        fill("reason", reason);
        click(FORM_SAVE);
    }

    private void transition(String status) {
        open(orderPath);
        click(By.cssSelector("main button[name='status'][value='" + status + "']"));
        if (status.equals("cancelled")) confirmDialog();
        waitForPath(orderPath);
    }

    private String detail(String label) {
        return visible(detailLocator(label)).getText();
    }

    private By detailLocator(String label) {
        return By.xpath("//main//dt[normalize-space()='" + label + "']/following-sibling::dd[1]");
    }

    private String articleId() {
        return articlePath.substring("/articles/".length());
    }

    private void open(String path) {
        browser.get(origin.resolve(path).toString());
    }

    private void waitForPath(String expected) {
        wait.until(driver -> path().equals(expected));
    }

    private String path() {
        return URI.create(browser.getCurrentUrl()).getPath();
    }

    private void fill(String name, String value) {
        var field = visible(By.name(name));
        field.clear();
        field.sendKeys(value);
    }

    private Select select(String name) {
        return new Select(visible(By.name(name)));
    }

    private WebElement visible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    private void click(By locator) {
        wait.until(ExpectedConditions.elementToBeClickable(locator)).click();
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Set " + name + " for the isolated acceptance app.");
        return value;
    }
}
