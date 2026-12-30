Feature: Critical StockFlow workflows

  Scenario: An administrator can sign in after an invalid attempt
    Given I open the protected catalogue without a session
    When I attempt to sign in with an incorrect password
    Then the login form reports invalid credentials
    When I sign in as the administrator
    Then the StockFlow dashboard is shown

  Scenario: An employee cannot access stock management
    Given I sign in as the demo employee
    When I try to open the stock entry form
    Then access to the stock entry form is denied

  Scenario: An administrator creates, searches, edits and archives a catalogue article
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    When I search for the article by its code
    Then the article appears in the catalogue
    When I change the article designation
    Then the new designation persists
    When I archive the article
    Then the catalogue search no longer finds it

  Scenario: Stock entries and exits are recorded and an overdraw is rejected
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    When I record an entry of 8 units
    And I record an exit of 3 units
    Then the available stock is 5 units
    When I attempt an exit of 6 units
    Then the exit is rejected for insufficient stock
    And the available stock is 5 units
    And the movement history shows the entry and the accepted exit

  Scenario: A supplier order is received without automatically changing stock
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And the available stock is 0 units
    When I create a supplier order for 4 units
    Then the order status is "Brouillon"
    When I mark the order as ordered
    Then the order status is "Commandée"
    When I mark the order as received
    Then the order status is "Reçue"
    And the available stock is 0 units

  Scenario: A catalogue-only role grants catalogue access without administration access
    Given I sign in as the administrator
    When I create a catalogue-only role and user through administration
    Then the new user can browse articles but cannot manage users or roles

  Scenario: An invalid password cannot create a user
    Given I sign in as the administrator
    When I attempt to create a user with a short password
    Then the form displays the password error and the user is absent

  Scenario: A supplier can be edited but cannot be deleted while linked
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    When I edit the supplier and attempt to delete it
    Then StockFlow keeps the supplier linked to its article

  Scenario: An internal request passes through department approval and stock release
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    When the employee requests 3 units of the article
    And the department head approves it and the stock manager releases it
    Then the requester sees the completed request and its delivery document link
    And the available stock is 5 units

  Scenario: Low stock appears in the dashboard, notifications and activity history
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    When I record an exit of 6 units
    Then the dashboard links to the low-stock article and the alert can be marked read
    And the audit records the stock change

  Scenario: A catalogue import reports an invalid row and exports the valid article
    Given I sign in as the administrator
    When I import a CSV with one valid row and one invalid row
    Then the filtered catalogue exports that article in CSV, Excel and PDF


  Scenario: XLSX import reports invalid data and preserves stock on update
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    When I import an XLSX workbook with a new article, an update and an invalid row
    Then the workbook changes only the valid articles and leaves existing stock at 8 units

  Scenario: An uploaded image is displayed and rejected replacement leaves it intact
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    When I upload a valid article image
    Then the article displays the uploaded image
    When I upload invalid image content
    Then the upload is rejected and the original image is unchanged

  Scenario: Marking every notification read affects only the signed-in account
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    And I record an exit of 6 units
    And I record an exit of 1 units
    When the stock manager marks all notifications read
    Then the manager's unread alerts are cleared and the administrator's alerts remain unread

  Scenario Outline: Closing an internal request without fulfilment never moves stock
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    When the employee requests 3 units of the article
    And the request is <action>
    Then the requester sees the terminal status "<status>" without a delivery document
    And the stock is still 8 units with only the original entry in history

    Examples:
      | action                       | status               |
      | cancelled by the requester   | Annulée              |
      | rejected by the department head | Rejetée par le chef  |
      | rejected by the stock manager | Rejetée par le stock |

  Scenario Outline: A cancelled supplier order cannot be received and never moves stock
    Given I sign in as the administrator
    And I create a supplier and an article in the catalogue
    And I record an entry of 8 units
    When I create a supplier order for 4 units
    And I cancel the order from "<status>"
    Then the order cannot be received after cancellation
    And the stock is still 8 units with only the original entry in history

    Examples:
      | status    |
      | Brouillon |
      | Commandée |
