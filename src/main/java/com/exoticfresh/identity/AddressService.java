package com.exoticfresh.identity;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class AddressService {

    private static final Pattern PINCODE_6 = Pattern.compile("^[1-9]\\d{5}$");

    public record AddressRequest(
            String label,
            String addressLine,
            String landmark,
            String area,
            String pincode,
            String googleMapsLink,
            Double latitude,
            Double longitude,
            boolean defaultAddress
    ) {}

    private final CustomerAddressRepository addressRepo;

    public AddressService(CustomerAddressRepository addressRepo) {
        this.addressRepo = addressRepo;
    }

    public List<CustomerAddress> listMyAddresses(Long userId) {
        return addressRepo.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(userId);
    }

    public CustomerAddress getUserAddress(Long userId, Long addressId) {
        return addressRepo.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Delivery address not found."));
    }

    @Transactional
    public CustomerAddress addAddress(Long userId, AddressRequest req) {
        validateAddress(req);
        boolean isFirst = addressRepo.countByUserId(userId) == 0;
        boolean makeDefault = isFirst || req.defaultAddress();

        if (makeDefault) {
            clearExistingDefault(userId);
        }

        CustomerAddress addr = new CustomerAddress();
        addr.setUserId(userId);
        applyFields(addr, req, makeDefault);
        return addressRepo.save(addr);
    }

    @Transactional
    public CustomerAddress updateAddress(Long userId, Long addressId, AddressRequest req) {
        validateAddress(req);
        CustomerAddress addr = getUserAddress(userId, addressId);
        boolean makeDefault = req.defaultAddress() || addr.isDefaultAddress();
        if (req.defaultAddress()) {
            clearExistingDefault(userId);
        }
        applyFields(addr, req, makeDefault);
        return addressRepo.save(addr);
    }

    @Transactional
    public List<CustomerAddress> setDefault(Long userId, Long addressId) {
        CustomerAddress target = getUserAddress(userId, addressId);
        clearExistingDefault(userId);
        target.setDefaultAddress(true);
        addressRepo.save(target);
        return listMyAddresses(userId);
    }

    @Transactional
    public List<CustomerAddress> deleteAddress(Long userId, Long addressId) {
        CustomerAddress target = getUserAddress(userId, addressId);
        if (addressRepo.countByUserId(userId) <= 1) {
            throw new IllegalStateException("Please keep at least one delivery address on your account.");
        }
        boolean wasDefault = target.isDefaultAddress();
        addressRepo.delete(target);

        if (wasDefault) {
            addressRepo.findFirstByUserIdOrderByDefaultAddressDescCreatedAtDesc(userId).ifPresent(next -> {
                next.setDefaultAddress(true);
                addressRepo.save(next);
            });
        }
        return listMyAddresses(userId);
    }

    private void validateAddress(AddressRequest req) {
        if (req.addressLine() == null || req.addressLine().trim().length() < 5) {
            throw new IllegalArgumentException("Please enter your complete delivery address (flat/shop, building, street).");
        }
        String pin = req.pincode() != null ? req.pincode().trim() : "";
        if (!PINCODE_6.matcher(pin).matches()) {
            throw new IllegalArgumentException("Please enter a valid 6-digit Pune pincode (e.g. 411038).");
        }
        if (!(pin.startsWith("411") || pin.startsWith("412"))) {
            throw new IllegalArgumentException("We currently deliver across Pune (pincodes starting with 411 or 412).");
        }
    }

    private void applyFields(CustomerAddress addr, AddressRequest req, boolean isDefault) {
        addr.setLabel(req.label() != null && !req.label().isBlank() ? req.label().trim() : "Home");
        addr.setAddressLine(req.addressLine().trim());
        addr.setLandmark(req.landmark() != null && !req.landmark().isBlank() ? req.landmark().trim() : null);
        addr.setArea(req.area() != null && !req.area().isBlank() ? req.area().trim() : "Pune");
        addr.setCity("Pune");
        addr.setPincode(req.pincode().trim());
        addr.setDefaultAddress(isDefault);

        String mapsLink = req.googleMapsLink() != null && !req.googleMapsLink().isBlank()
                ? req.googleMapsLink().trim() : null;
        addr.setGoogleMapsLink(mapsLink);

        Double lat = req.latitude();
        Double lng = req.longitude();
        if ((lat == null || lng == null) && mapsLink != null) {
            var parsed = GoogleMapsLinkParser.extractLatLng(mapsLink);
            if (parsed.isPresent()) {
                lat = parsed.get()[0];
                lng = parsed.get()[1];
            }
        }
        addr.setLatitude(lat);
        addr.setLongitude(lng);
    }

    private void clearExistingDefault(Long userId) {
        for (CustomerAddress existing : addressRepo.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(userId)) {
            if (existing.isDefaultAddress()) {
                existing.setDefaultAddress(false);
                addressRepo.save(existing);
            }
        }
    }
}
