package com.exoticfresh.identity;

import com.exoticfresh.notifications.WhatsAppNotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Pattern INDIAN_10_DIGIT = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static class OtpEntry {
        final String otp;
        final Instant expiresAt;
        int failedAttempts;

        OtpEntry(String otp, Instant expiresAt) {
            this.otp = otp;
            this.expiresAt = expiresAt;
        }
    }

    public record SessionView(
            Long id,
            String phone,
            String fullName,
            String email,
            UserRole role,
            String roleLabel,
            boolean staff,
            boolean profileCompleted,
            List<CustomerAddress> addresses
    ) {}

    public record OnboardingRequest(
            String fullName,
            String email,
            String addressLabel,
            String addressLine,
            String landmark,
            String area,
            String pincode,
            String googleMapsLink,
            Double latitude,
            Double longitude
    ) {}

    private final UserRepository userRepository;
    private final AddressService addressService;
    private final WhatsAppNotificationService whatsAppService;
    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public AuthService(UserRepository userRepository,
                       AddressService addressService,
                       WhatsAppNotificationService whatsAppService) {
        this.userRepository = userRepository;
        this.addressService = addressService;
        this.whatsAppService = whatsAppService;
    }

    public Map<String, Object> requestWhatsAppOtp(String rawPhone) {
        String phone = normalizeIndianPhone(rawPhone);

        userRepository.findByPhone(phone).ifPresent(existing -> {
            if (!existing.isActive()) {
                throw new IllegalStateException("This mobile account is deactivated. Please contact ExoticFresh support.");
            }
        });

        String otp = String.format("%06d", random.nextInt(1_000_000));
        otpStore.put(phone, new OtpEntry(otp, Instant.now().plusSeconds(300)));

        whatsAppService.sendToCustomer(
                phone,
                "AUTHENTICATION_OTP",
                null,
                "Your ExoticFresh verification code is " + otp + ". Valid for 5 minutes."
        );

        // Print OTP only in the backend terminal console for clean client-ready UI testing
        log.info("\n============================================================\n" +
                 "  [EXOTICFRESH WHATSAPP OTP]\n" +
                 "  Mobile : {}\n" +
                 "  OTP    : {} (valid for 5 minutes)\n" +
                 "============================================================", phone, otp);

        return Map.of(
                "phone", phone,
                "maskedPhone", maskPhone(phone),
                "expiresInSeconds", 300,
                "message", "Verification code sent to your WhatsApp."
        );
    }

    @Transactional
    public AppUser verifyWhatsAppOtp(String rawPhone, String otp) {
        String phone = normalizeIndianPhone(rawPhone);
        OtpEntry entry = otpStore.get(phone);

        if (entry == null || Instant.now().isAfter(entry.expiresAt)) {
            otpStore.remove(phone);
            throw new IllegalArgumentException("Verification code expired. Please request a new code.");
        }
        if (entry.failedAttempts >= 5) {
            otpStore.remove(phone);
            throw new IllegalArgumentException("Too many incorrect attempts. Please request a new verification code.");
        }
        if (otp == null || !entry.otp.equals(otp.trim())) {
            entry.failedAttempts++;
            throw new IllegalArgumentException("Incorrect verification code. Please check WhatsApp and try again.");
        }

        otpStore.remove(phone);

        return userRepository.findByPhone(phone).map(existing -> {
            if (!existing.isActive()) {
                throw new IllegalStateException("This account has been deactivated. Contact ExoticFresh admin.");
            }
            return existing;
        }).orElseGet(() -> {
            AppUser customer = new AppUser();
            customer.setPhone(phone);
            customer.setRole(UserRole.CUSTOMER);
            customer.setActive(true);
            customer.setProfileCompleted(false);
            return userRepository.save(customer);
        });
    }

    @Transactional
    public SessionView completeCustomerOnboarding(AppUser user, OnboardingRequest req) {
        if (req.fullName() == null || req.fullName().trim().length() < 2) {
            throw new IllegalArgumentException("Please enter your full name.");
        }
        String cleanEmail = cleanOptionalEmail(req.email());

        user.setFullName(req.fullName().trim());
        user.setEmail(cleanEmail);
        user.setProfileCompleted(true);
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);

        addressService.addAddress(user.getId(), new AddressService.AddressRequest(
                req.addressLabel() != null && !req.addressLabel().isBlank() ? req.addressLabel() : "Home",
                req.addressLine(),
                req.landmark(),
                req.area(),
                req.pincode(),
                req.googleMapsLink(),
                req.latitude(),
                req.longitude(),
                true
        ));

        whatsAppService.sendToCustomer(
                user.getPhone(),
                "UTILITY_ORDER",
                null,
                "Welcome to ExoticFresh, " + user.getFullName() + "! Your Pune delivery account is ready."
        );

        return toSessionView(user);
    }

    @Transactional
    public SessionView updateProfile(AppUser user, String fullName, String email) {
        if (fullName == null || fullName.trim().length() < 2) {
            throw new IllegalArgumentException("Please enter a valid full name.");
        }
        user.setFullName(fullName.trim());
        user.setEmail(cleanOptionalEmail(email));
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        return toSessionView(user);
    }

    public SessionView toSessionView(AppUser user) {
        List<CustomerAddress> addresses = user.getRole() == UserRole.CUSTOMER
                ? addressService.listMyAddresses(user.getId())
                : List.of();
        return new SessionView(
                user.getId(),
                user.getPhone(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.getRole().displayLabel(),
                user.getRole().isStaff(),
                user.isProfileCompleted(),
                addresses
        );
    }

    public AppUser getUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Account not found."));
    }

    // Package-private accessor used strictly by automated tests to verify console-only OTP flow
    String peekOtpForTesting(String rawPhone) {
        OtpEntry entry = otpStore.get(normalizeIndianPhone(rawPhone));
        return entry != null ? entry.otp : null;
    }

    public static String normalizeIndianPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new IllegalArgumentException("Please enter your 10-digit mobile number.");
        }
        String digits = rawPhone.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!INDIAN_10_DIGIT.matcher(digits).matches()) {
            throw new IllegalArgumentException("Please enter a valid 10-digit Indian mobile number.");
        }
        return "+91" + digits;
    }

    public static String cleanOptionalEmail(String email) {
        if (email == null || email.isBlank()) return null;
        String trimmed = email.trim().toLowerCase();
        if (!EMAIL_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Please enter a valid email address or leave it blank.");
        }
        return trimmed;
    }

    private String maskPhone(String phone) {
        if (phone.length() >= 13) {
            return phone.substring(0, 5) + " •••• " + phone.substring(phone.length() - 4);
        }
        return phone;
    }

    public static double[] areaCoordinates(String area) {
        if (area == null) return new double[]{18.5204, 73.8567};
        return switch (area.toLowerCase()) {
            case "kothrud" -> new double[]{18.5074, 73.8077};
            case "baner" -> new double[]{18.5590, 73.7868};
            case "hinjewadi" -> new double[]{18.5913, 73.7389};
            case "viman nagar" -> new double[]{18.5679, 73.9143};
            case "koregaon park" -> new double[]{18.5362, 73.8940};
            case "wakad" -> new double[]{18.5987, 73.7688};
            case "hadapsar" -> new double[]{18.5089, 73.9259};
            case "aundh" -> new double[]{18.5580, 73.8075};
            case "shivajinagar" -> new double[]{18.5308, 73.8475};
            default -> new double[]{18.5204, 73.8567};
        };
    }
}
