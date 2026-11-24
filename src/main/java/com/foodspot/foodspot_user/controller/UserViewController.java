
package com.foodspot.foodspot_user.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.foodspot.foodspot_user.model.SavedSpotModel;
import com.foodspot.foodspot_user.model.SpotModel;
import com.foodspot.foodspot_user.model.UserModel;
import com.foodspot.foodspot_user.model.UserRatingModel;
import com.foodspot.foodspot_user.repository.NewSpotRepository;
import com.foodspot.foodspot_user.repository.SavedSpotRepository;
import com.foodspot.foodspot_user.repository.UserRatingRepository;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
public class UserViewController {

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private UserRatingRepository userRatingRepository;

    @Autowired
    private SavedSpotRepository savedSpotRepository;

    @Autowired
    private NewSpotRepository newSpotRepository;

    // =========================================================
    // PUBLIC HOMEPAGE
    // Guests and logged-in users can access the homepage.
    // =========================================================

  @GetMapping({"/", "/home", "/foodspothome"})
    public String index(
            @RequestParam(value = "district", required = false) String district,
            @RequestParam(value = "filter", required = false) String filter,
            @RequestParam(value = "ajax", required = false) Boolean ajax,
            HttpSession session,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {

        // Get logged-in user details if a session exists.
        // Guests are also allowed to browse the homepage.

        String loggedInEmail = (session != null)
                ? (String) session.getAttribute("loggedInUserEmail")
                : null;

        UserModel loggedInUser = null;

        if (loggedInEmail != null) {
            Query userQuery = new Query(
                    Criteria.where("email").is(loggedInEmail));

            loggedInUser = mongoTemplate.findOne(
                    userQuery, UserModel.class, "User");
        }

        // Add user details only when logged in.

        if (loggedInUser != null) {
            model.addAttribute("userName", loggedInUser.getName());
            model.addAttribute("userEmail", loggedInUser.getEmail());
            model.addAttribute("userCreatedAt", loggedInUser.getCreatedAt());
        } else {
            model.addAttribute("userName", "User");
            model.addAttribute("userEmail", null);
        }

        // Count rated spots.

        long userRatedCount = 0;

        if (loggedInUser != null && loggedInUser.getId() != null) {
            userRatedCount =
                    userRatingRepository.countByUserId(loggedInUser.getId());
        }

        model.addAttribute("userRatedCount", userRatedCount);

        // Count saved spots.

        long userSavedCount = 0;

        if (loggedInUser != null && loggedInUser.getId() != null) {
            userSavedCount =
                    savedSpotRepository.countByUserId(loggedInUser.getId());
        }

        model.addAttribute("userSavedCount", userSavedCount);

        // Count shared spots.

        long userSharedCount = 0;

        if (loggedInUser != null && loggedInUser.getId() != null) {
            userSharedCount =
                    newSpotRepository.countByUserId(loggedInUser.getId());
        }

        model.addAttribute("userSharedCount", userSharedCount);

        // Build the food spot query.

        Query query = new Query();

        // District filter.

        if (district != null
                && !district.trim().isEmpty()
                && !district.equalsIgnoreCase("all")) {

            query.addCriteria(Criteria.where("district").is(district));

        } else {
            district = null;
        }

        // Food category filters.

        if (filter != null
                && !filter.trim().isEmpty()
                && !filter.equalsIgnoreCase("all")) {

            if (filter.equalsIgnoreCase("stayin")) {

                query.addCriteria(Criteria.where("stayIn").is(true));

            } else if (filter.equalsIgnoreCase("nonveg")) {

                query.addCriteria(Criteria.where("nonveg").is(true));

            } else if (filter.equalsIgnoreCase("veg")) {

                query.addCriteria(Criteria.where("veg").is(true));

            } else if (filter.equalsIgnoreCase("coolbar")) {

                query.addCriteria(Criteria.where("coolbar").is(true));

            } else if (filter.equalsIgnoreCase("saved")) {

                // Only logged-in users can view saved spots.

                if (loggedInUser != null) {

                    List<SavedSpotModel> userSaves =
                            savedSpotRepository.findByUserId(
                                    loggedInUser.getId());

                    List<String> savedSpotIds = userSaves.stream()
                            .map(SavedSpotModel::getSpotId)
                            .collect(Collectors.toList());

                    query.addCriteria(
                            Criteria.where("_id").in(
                                    savedSpotIds.isEmpty()
                                            ? List.of("none")
                                            : savedSpotIds
                            )
                    );

                } else {

                    // Guests should see no results in Saved filter.

                    query.addCriteria(
                            Criteria.where("_id").in(List.of("none")));
                }
            }

        } else {
            filter = null;
        }

        // Fetch food spots.

        List<SpotModel> spots =
                mongoTemplate.find(query, SpotModel.class, "Spots");

        // Fetch saved spot IDs for the logged-in user.

        List<String> userSavedSpotIds = Collections.emptyList();

        if (loggedInUser != null && loggedInUser.getId() != null) {

            userSavedSpotIds = savedSpotRepository
                    .findByUserId(loggedInUser.getId())
                    .stream()
                    .map(SavedSpotModel::getSpotId)
                    .collect(Collectors.toList());
        }

        // Fetch ratings for displayed spots only.

        List<String> spotIds = spots.stream()
                .map(SpotModel::getId)
                .collect(Collectors.toList());

        List<UserRatingModel> relevantRatings =
                spotIds.isEmpty()
                        ? Collections.emptyList()
                        : userRatingRepository.findBySpotIdIn(spotIds);

        Map<String, List<UserRatingModel>> ratingsBySpotId =
                relevantRatings.stream()
                        .collect(Collectors.groupingBy(
                                UserRatingModel::getSpotId));

        // Fetch current user's individual reviews.

        Map<String, UserRatingModel> userReviewsMap = new HashMap<>();

        if (loggedInUser != null
                && loggedInUser.getId() != null
                && !spotIds.isEmpty()) {

            List<UserRatingModel> myReviews =
                    userRatingRepository.findByUserIdAndSpotIdIn(
                            loggedInUser.getId(), spotIds);

            for (UserRatingModel review : myReviews) {
                userReviewsMap.put(review.getSpotId(), review);
            }
        }

        // Calculate average ratings and counts.

        Map<String, Double> spotAverages = new HashMap<>();
        Map<String, Integer> spotCounts = new HashMap<>();

        for (SpotModel spot : spots) {

            int adminRatings = spot.getAdminRatings();

            double userRatingsSum =
                    (spot.getRatings() != null)
                            ? spot.getRatings()
                            : 0.0;

            double totalSum = adminRatings + userRatingsSum;

            List<UserRatingModel> userReviews =
                    ratingsBySpotId.getOrDefault(
                            spot.getId(), Collections.emptyList());

            int totalUsers = userReviews.size() + 1;

            double averageRating = 0.0;

            if (totalUsers > 0) {
                averageRating = totalSum / totalUsers;
                averageRating =
                        Math.round(averageRating * 100.0) / 100.0;
            }

            spotAverages.put(spot.getId(), averageRating);
            spotCounts.put(spot.getId(), totalUsers);
        }

        // Top spots filter.

        if (filter != null && filter.equalsIgnoreCase("top")) {

            spots = spots.stream()
                    .filter(spot -> {
                        double avg = spotAverages.getOrDefault(
                                spot.getId(), 0.0);

                        return avg >= 4.0 && avg <= 5.0;
                    })
                    .collect(Collectors.toList());
        }

        // Send data to Thymeleaf.

        model.addAttribute("spots", spots);
        model.addAttribute("spotAverages", spotAverages);
        model.addAttribute("spotCounts", spotCounts);
        model.addAttribute("userSavedSpotIds", userSavedSpotIds);
        model.addAttribute("userReviewsMap", userReviewsMap);
        model.addAttribute("selectedDistrict", district);
        model.addAttribute("selectedFilter", filter);

        // Handle AJAX requests.

        boolean isAjaxRequest =
                (ajax != null && ajax)
                || "XMLHttpRequest".equals(
                        request.getHeader("X-Requested-With"));

        if (isAjaxRequest) {
            return "foodspothome :: spotSectionFragment";
        }

        return "foodspothome";
    }

    // =========================================================
    // SAVE / UNSAVE FOOD SPOT
    // Login required.
    // =========================================================

    @PostMapping("/api/auth/toggle-save")
    @ResponseBody
    public ResponseEntity<?> toggleSaveSpot(
            @RequestBody Map<String, String> request,
            HttpSession session) {

        String loggedInEmail =
                (session != null)
                        ? (String) session.getAttribute("loggedInUserEmail")
                        : null;

        // Protect save functionality.

        if (loggedInEmail == null) {
            return ResponseEntity.status(401).body("Unauthorized");
        }

        Query userQuery = new Query(
                Criteria.where("email").is(loggedInEmail));

        UserModel loggedInUser = mongoTemplate.findOne(
                userQuery, UserModel.class, "User");

        if (loggedInUser == null) {
            return ResponseEntity.status(404).body("User not found");
        }

        String spotId = request.get("spotId");

        if (spotId == null || spotId.trim().isEmpty()) {
            return ResponseEntity.badRequest().body("Spot ID missing");
        }

        Optional<SavedSpotModel> existing =
                savedSpotRepository.findByUserIdAndSpotId(
                        loggedInUser.getId(), spotId);

        boolean isSaved;

        if (existing.isPresent()) {

            savedSpotRepository.delete(existing.get());
            isSaved = false;

        } else {

            savedSpotRepository.save(
                    new SavedSpotModel(loggedInUser.getId(), spotId));

            isSaved = true;
        }

        // Recalculate saved count.

        long updatedSavedCount =
                savedSpotRepository.countByUserId(loggedInUser.getId());

        return ResponseEntity.ok(
                Map.of(
                        "saved", isSaved,
                        "savedCount", updatedSavedCount
                )
        );
    }
}
