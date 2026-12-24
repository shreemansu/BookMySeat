package com.bms.user.serviceimpl;

import com.bms.shared.exceptions.ConflictException;
import com.bms.user.dto.UserRequest;
import com.bms.user.repository.UserRepository;
import com.bms.user.service.UserService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepo;

    public UserServiceImpl(UserRepository userRepo) {
        this.userRepo = userRepo;
    }

    @Transactional
    @Override
    public String createUserService(UserRequest request) {
        try {
            Long userid=userRepo.createUser(request.email(),request.fullName());
            return "user created"+userid;
        } catch (DuplicateKeyException e) {
            throw new ConflictException("User already exists",e);
        }
    }
}
