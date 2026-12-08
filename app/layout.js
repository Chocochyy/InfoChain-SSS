import "./globals.css";
import { InfoChainProvider } from "@/context/InfoChainContext";
import AppShell from "@/components/AppShell";

export const metadata = {
  title: "InfoChain — Know what's happening near you",
  description:
    "Road closures, floods, events, and safety alerts for your area — powered by the SSS Concept and Firebase.",
};

export const viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
};

export default function RootLayout({ children }) {
  return (
    <html lang="en">
      <body>
        <InfoChainProvider>
          <AppShell>{children}</AppShell>
        </InfoChainProvider>
      </body>
    </html>
  );
}
