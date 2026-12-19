# PrintQ

PrintQ lets customers send print jobs (PDF, JPG, PNG, Aadhaar 2-up, Passport photo grids) to a local print shop by short link or QR code—without WhatsApp or email.

- **Frontend**: React + Vite + Tailwind CSS (`frontend/`)
- **Backend**: Java 21 + Spring Boot 3 + Flyway (`backend/`)
- **Database & Storage**: PostgreSQL + S3-compatible storage (Supabase)

See [DEPLOYMENT.md](DEPLOYMENT.md) for deployment instructions.

---

## Silent Printing in Chrome (`--kiosk-printing`)

By default, clicking **Print** in the shop owner dashboard opens the browser's print dialog so you can pick the printer, copies, and page range.

If you want the **Print** button to print straight to your **default printer** with **no print dialog**, launch Google Chrome with the `--kiosk-printing` flag:

1. **Close all running Chrome windows** completely (check the system tray / Task Manager to ensure no background `chrome.exe` processes remain).
2. **Set your shop printer as the OS default printer** (Windows: *Settings → Bluetooth & devices → Printers & scanners → Set as default*; macOS: *System Settings → Printers & Scanners → Default printer*).
3. **Launch Chrome with `--kiosk-printing`**:

   - **Windows (Command Prompt / Shortcut Target):**
     ```bat
     "C:\Program Files\Google\Chrome\Application\chrome.exe" --kiosk-printing
     ```
     *(Tip: Right-click your PrintQ Chrome desktop shortcut → **Properties** → append ` --kiosk-printing` to the end of the **Target** field, after the closing quote.)*

   - **macOS (Terminal):**
     ```bash
     /Applications/Google\ Chrome.app/Contents/MacOS/Google\ Chrome --kiosk-printing
     ```

   - **Linux:**
     ```bash
     google-chrome --kiosk-printing
     ```

4. Open your PrintQ Shop Dashboard in that Chrome window. Clicking **Print** will now send PDFs and images directly to the default printer without showing a dialog.
